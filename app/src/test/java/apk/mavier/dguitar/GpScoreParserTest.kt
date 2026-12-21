package apk.mavier.dguitar

import apk.mavier.dguitar.gp.GpParseException
import apk.mavier.dguitar.gp.GpScoreParser
import apk.mavier.dguitar.gp.GpSong
import apk.mavier.dguitar.gp.GpTechnique
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpScoreParserTest {

    private fun resource(name: String): ByteArray =
        javaClass.getResourceAsStream("/gp/$name")?.use { it.readBytes() }
            ?: error("Missing fixture $name")

    private fun parse(name: String): GpSong = GpScoreParser.parse(resource(name))

    @Test
    fun parsesGp4FixtureWithTuningBarsAndTiming() {
        val song = parse("cumpleanios.gp4")

        assertEquals(120, song.tempo)
        assertEquals(8, song.bars.size)
        assertEquals(1, song.tracks.size)
        assertEquals(16_000L, song.durationMs)

        val track = song.tracks.single()
        assertEquals(listOf(64, 59, 55, 50, 45, 40), track.tuning)
        assertEquals(26, track.notes.size)
        assertEquals(3, track.maxFret)
        assertTrue(track.notes.all { it.technique == GpTechnique.NORMAL })
        assertTrue(track.notes.all { it.stringIndex in track.tuning.indices })
        assertTrue(track.notes.all { it.midi == track.tuning[it.stringIndex] + track.capo + it.fret })
        assertTrue(track.notes.all { it.startMs >= 0L && it.endMs > it.startMs && it.endMs <= song.durationMs })
        assertEquals(track.notes.sortedBy { it.startMs }, track.notes)

        var cursor = 0L
        for (bar in song.bars) {
            assertEquals(cursor, bar.startMs)
            assertTrue(bar.endMs > bar.startMs)
            cursor = bar.endMs
            assertEquals(4, bar.timeSignatureNumerator)
            assertEquals(4, bar.timeSignatureDenominator)
        }
        assertEquals(16_000L, song.bars.last().endMs)
    }

    @Test
    fun parsesGp5FixtureWithMultipleTracksAndPolyphony() {
        val song = parse("la_cucaracha.gp")

        assertEquals("La Cucaracha", song.title)
        assertEquals("Misc Traditional", song.artist)
        assertEquals(180, song.tempo)
        assertEquals(50, song.bars.size)
        assertEquals(2, song.tracks.size)
        assertEquals(66_666L, song.durationMs)

        var previousStart = -1L
        for (bar in song.bars) {
            assertTrue(bar.startMs > previousStart)
            previousStart = bar.startMs
        }
        assertEquals(0L, song.bars.first().startMs)
        assertEquals(song.durationMs, song.bars.last().endMs)

        val guitar = song.tracks[0]
        val bass = song.tracks[1]
        assertEquals(6, guitar.tuning.size)
        assertEquals(199, guitar.notes.size)
        assertEquals("Bass Standard Tuning", bass.tuningName)
        assertEquals(listOf(43, 38, 33, 28), bass.tuning)
        assertEquals(152, bass.notes.size)
        assertTrue(bass.notes.all { it.stringIndex in 0..3 })
        assertTrue(bass.notes.all { it.midi == bass.tuning[it.stringIndex] + bass.capo + it.fret })

        // The fixture contains two-note chords: both notes must be active/start together.
        val chordTrack = song.tracks.indexOfFirst { track ->
            track.notes.groupBy { it.startMs }.any { it.value.size >= 2 }
        }
        assertTrue(chordTrack >= 0)
        val chordStart = song.tracks[chordTrack].notes
            .groupBy { it.startMs }
            .entries
            .first { it.value.size >= 2 }
            .key
        val chord = song.activeNotes(chordTrack, chordStart)
        assertTrue(chord.size >= 2)
        assertEquals(chordStart, song.activeNotes(chordTrack, chordStart).maxOf { it.startMs })
        val starting = song.notesStartingIn(chordTrack, chordStart, chordStart + 1)
        assertTrue(starting.size >= 2)
        assertEquals(chord.map { it.id }.toSet(), starting.map { it.id }.toSet())
        assertEquals(2, chord.map { it.midi }.toSet().size)

        // Bass notes are independent from the guitar track index.
        val bassFirst = bass.notes.first().startMs
        assertTrue(song.activeNotes(1, bassFirst).any { it.trackIndex == 1 })
        assertTrue(guitar.notes.none { it.trackIndex != 0 })
        assertTrue(bass.notes.all { it.trackIndex == 1 })
    }

    @Test
    fun rejectsEmptyAndInvalidFiles() {
        val empty = runCatching { GpScoreParser.parse(ByteArray(0)) }.exceptionOrNull()
        assertTrue(empty is GpParseException)

        val garbage = runCatching {
            GpScoreParser.parse("not a guitar pro file".toByteArray())
        }.exceptionOrNull()
        assertNotNull(garbage)
        assertTrue(garbage is GpParseException)
        assertFalse(garbage!!.message.isNullOrBlank())
    }
}
