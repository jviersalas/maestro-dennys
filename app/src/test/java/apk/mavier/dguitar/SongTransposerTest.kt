package apk.mavier.dguitar

import apk.mavier.dguitar.domain.model.Chords
import apk.mavier.dguitar.domain.model.Song
import apk.mavier.dguitar.domain.model.SongChord
import apk.mavier.dguitar.domain.model.SongMeter
import apk.mavier.dguitar.domain.model.SongTransposer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SongTransposerTest {

    private fun song(
        transpose: Int = 0,
        capo: Int = 0
    ) = Song(
        id = "song",
        title = "Prueba",
        transpose = transpose,
        capo = capo
    )

    @Test
    fun transposeMovesRootAndBass() {
        val chord = SongChord(7, Chords.MAJOR, bassPc = 11)

        val moved = SongTransposer.transpose(chord, 2)

        assertEquals(9, moved.rootPc)
        assertEquals(1, moved.bassPc)
        assertEquals(Chords.MAJOR, moved.quality)
    }

    @Test
    fun displayUsesOnlyTheSongTranspose() {
        val chord = SongChord(7, Chords.MAJOR)

        val displayed = SongTransposer.display(chord, song(transpose = 3, capo = 5))

        assertEquals(10, displayed.rootPc)
    }

    @Test
    fun soundingAddsTransposeAndCapo() {
        val chord = SongChord(7, Chords.MAJOR, bassPc = 11)

        val sounding = SongTransposer.sounding(
            chord,
            song(transpose = -2, capo = 5)
        )

        assertEquals(10, sounding.rootPc)
        assertEquals(2, sounding.bassPc)
    }

    @Test
    fun fullOctavesDoNotChangeTheChord() {
        val chord = SongChord(4, Chords.MINOR)

        assertEquals(chord, SongTransposer.transpose(chord, 12))
        assertEquals(chord, SongTransposer.transpose(chord, -12))
        assertSame(chord, SongTransposer.transpose(chord, 0))
    }

    @Test
    fun negativeTransposeWrapsAround() {
        val chord = SongChord(1, Chords.MAJOR)

        val moved = SongTransposer.transpose(chord, -3)

        assertEquals(10, moved.rootPc)
    }

    @Test
    fun meterDefaultsToFourFour() {
        assertEquals(SongMeter.FOUR_FOUR, Song(id = "x", title = "x").meter)
    }
}
