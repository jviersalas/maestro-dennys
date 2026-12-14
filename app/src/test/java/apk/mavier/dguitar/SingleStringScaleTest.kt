package apk.mavier.dguitar

import apk.mavier.dguitar.domain.model.Pitch
import apk.mavier.dguitar.domain.model.Scales
import apk.mavier.dguitar.domain.model.SingleStringScale
import apk.mavier.dguitar.domain.model.Tunings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SingleStringScaleTest {

    @Test
    fun cMajorOnAStringMatchesReferenceStrip() {
        val positions = SingleStringScale.positions(
            rootPc = 0,
            scale = Scales.MAJOR,
            openMidi = 45
        )
        assertEquals(listOf(3, 5, 7, 8, 10, 12, 14, 15), positions.map { it.fret })
        assertEquals(listOf("R", "2", "3", "4", "5", "6", "7", "R"), positions.map { it.label })
        assertEquals(listOf(0, 2, 4, 5, 7, 9, 11, 12), positions.map { it.cellIndex })
        assertTrue(positions.first().isRoot)
        assertTrue(positions.last().isRoot)
    }

    @Test
    fun pentatonicMinorUsesScaleDegreeNames() {
        val positions = SingleStringScale.positions(
            rootPc = 9,
            scale = Scales.PENTATONIC_MINOR,
            openMidi = 40
        )
        assertEquals(5, SingleStringScale.rootFret(9, 40))
        assertEquals(listOf(5, 8, 10, 12, 15, 17), positions.map { it.fret })
        assertEquals(listOf("R", "b3", "4", "5", "b7", "R"), positions.map { it.label })
    }

    @Test
    fun rootOnOpenStringStartsAtFretZero() {
        val positions = SingleStringScale.positions(
            rootPc = 4,
            scale = Scales.NATURAL_MINOR,
            openMidi = 40
        )
        assertEquals(0, SingleStringScale.rootFret(4, 40))
        assertEquals(listOf(0, 2, 3, 5, 7, 8, 10, 12), positions.map { it.fret })
        assertEquals(
            listOf("R", "2", "b3", "4", "5", "b6", "b7", "R"),
            positions.map { it.label }
        )
    }

    @Test
    fun rootOnFretElevenReachesFretTwentyThree() {
        val rootPc = Pitch.pitchClass(40 + 11)
        val positions = SingleStringScale.positions(
            rootPc = rootPc,
            scale = Scales.MAJOR,
            openMidi = 40
        )
        assertEquals(11, SingleStringScale.rootFret(rootPc, 40))
        assertEquals(11, positions.first().fret)
        assertEquals(23, positions.last().fret)
        assertEquals("R", positions.last().label)
    }

    @Test
    fun defaultStringPrefersAString() {
        assertEquals(4, SingleStringScale.defaultStringIndex(Tunings.STANDARD))
        assertEquals(2, SingleStringScale.defaultStringIndex(Tunings.BASS_4))
        assertEquals(2, SingleStringScale.defaultStringIndex(Tunings.BASS_5))
    }

    @Test
    fun defaultStringFallsBackToLowestWhenThereIsNoAString() {
        val tuning = Tunings.HALF_STEP_DOWN
        val index = SingleStringScale.defaultStringIndex(tuning)
        assertEquals(tuning.strings.lastIndex, index)
        assertTrue(tuning.strings.none { Pitch.pitchClass(it.openMidi) == 9 })
    }
}
