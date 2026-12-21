package apk.mavier.dguitar

import apk.mavier.dguitar.gp.GpBar
import apk.mavier.dguitar.gp.GpNote
import apk.mavier.dguitar.gp.GpSong
import apk.mavier.dguitar.gp.GpTechnique
import apk.mavier.dguitar.gp.GpTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GpModelsTest {

    private fun note(
        id: Long,
        track: Int,
        string: Int,
        fret: Int,
        start: Long,
        end: Long,
        technique: GpTechnique = GpTechnique.NORMAL
    ) = GpNote(
        id = id,
        trackIndex = track,
        barIndex = 0,
        beatIndex = 0,
        stringIndex = string,
        fret = fret,
        midi = 64 + fret,
        startMs = start,
        endMs = end,
        techniques = setOf(technique),
        technique = technique
    )

    private fun song(): GpSong {
        val guitar = GpTrack(
            index = 0,
            name = "Guitar",
            tuning = listOf(64, 59, 55, 50, 45, 40),
            tuningName = "Standard",
            capo = 0,
            notes = listOf(
                note(1, 0, 0, 0, 0, 500),
                note(2, 0, 1, 2, 0, 500, GpTechnique.HAMMER_ON),
                note(3, 0, 2, 2, 500, 1000, GpTechnique.BEND),
                note(4, 0, 3, 0, 1000, 1800)
            ),
            maxFret = 2
        )
        val bass = GpTrack(
            index = 1,
            name = "Bass",
            tuning = listOf(43, 38, 33, 28),
            tuningName = "Bass",
            capo = 0,
            notes = listOf(note(5, 1, 0, 0, 0, 1000)),
            maxFret = 0
        )
        return GpSong(
            title = "Test",
            artist = "",
            album = "",
            tempo = 120,
            bars = listOf(
                GpBar(0, 1, 0, 1000, 4, 4),
                GpBar(1, 2, 1000, 2000, 4, 4)
            ),
            tracks = listOf(guitar, bass),
            durationMs = 2000
        )
    }

    @Test
    fun activeNotesIncludesEveryNoteOfAChord() {
        val song = song()
        val active = song.activeNotes(0, 0)
        assertEquals(setOf(1L, 2L), active.map { it.id }.toSet())
        assertEquals(setOf(1L, 2L), song.activeNotes(0, 250).map { it.id }.toSet())
        assertEquals(listOf(3L), song.activeNotes(0, 500).map { it.id })
        assertTrue(song.activeNotes(0, 500).none { it.id == 1L })
        assertTrue(song.activeNotes(0, 2000).isEmpty())
        assertTrue(song.activeNotes(0, -10).isEmpty())
    }

    @Test
    fun queriesStayIsolatedPerTrack() {
        val song = song()
        assertEquals(listOf(5L), song.activeNotes(1, 200).map { it.id })
        assertTrue(song.activeNotes(1, 1000).isEmpty())
        assertTrue(song.activeNotes(2, 0).isEmpty())
        assertTrue(song.notesStartingIn(2, 0, 6000).isEmpty())
    }

    @Test
    fun startingAndNextOnsetQueriesIncludeWholeChords() {
        val song = song()
        val starting = song.notesStartingIn(0, 0, 500)
        assertEquals(setOf(1L, 2L), starting.map { it.id }.toSet())

        val next = song.nextOnsetNotes(0, 0)
        assertEquals(listOf(3L), next.map { it.id })
        val future = song.nextOnsetNotes(0, 500)
        assertEquals(listOf(4L), future.map { it.id })
        assertTrue(song.nextOnsetNotes(0, 1800).isEmpty())
        assertEquals(setOf(1L, 2L), song.nextOnsetNotes(0, -100).map { it.id }.toSet())

        assertEquals(listOf(3L), song.notesStartingIn(0, 100, 1000).map { it.id })
    }

    @Test
    fun notesStartingInAllMergeEveryTrackInTimeOrder() {
        val song = song()
        assertEquals(listOf(1L, 2L, 5L), song.notesStartingInAll(0, 500).map { it.id })
        assertEquals(listOf(3L), song.notesStartingInAll(500, 1000).map { it.id })
        assertEquals(listOf(4L), song.notesStartingInAll(1000, 1800).map { it.id })
        assertTrue(song.notesStartingInAll(1000, 1000).isEmpty())
    }

    @Test
    fun tracksWithFewerThanSixStringsAreBass() {
        val song = song()
        assertTrue(!song.tracks[0].isBass)
        assertTrue(song.tracks[1].isBass)
    }

    @Test
    fun barIndexTracksPlaybackPosition() {
        val song = song()
        assertEquals(0, song.barIndexAt(0))
        assertEquals(0, song.barIndexAt(999))
        assertEquals(1, song.barIndexAt(1000))
        assertEquals(1, song.barIndexAt(5000))
    }
}
