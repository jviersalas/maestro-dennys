package apk.mavier.dguitar

import apk.mavier.dguitar.domain.model.Chords
import apk.mavier.dguitar.domain.model.Pitch
import apk.mavier.dguitar.domain.model.TriadGroups
import apk.mavier.dguitar.domain.model.Tunings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TriadGroupsTest {

    private val standard = Tunings.STANDARD

    @Test
    fun doubledNoteInFourStringTriadVoicingIsDropped() {
        // C major on D-G-B-e: C, E, G, C (frets 10, 9, 8, 8).
        val triad = TriadGroups.triadPositions(
            frets = mapOf(3 to 10, 2 to 9, 1 to 8, 0 to 8),
            tuning = standard,
            rootPc = 0,
            quality = Chords.MAJOR
        )

        assertNotNull(triad)
        assertEquals(3, triad!!.size)
        assertEquals(setOf(0, 4, 7), pitchClasses(triad))
        assertEquals(mapOf(2 to 9, 1 to 8, 0 to 8), triad)
    }

    @Test
    fun extendedFourStringVoicingKeepsOnlyRootThirdAndFifth() {
        // C7 on D-G-B-e: C, E, G, Bb (frets 10, 9, 8, 6).
        val triad = TriadGroups.triadPositions(
            frets = mapOf(3 to 10, 2 to 9, 1 to 8, 0 to 6),
            tuning = standard,
            rootPc = 0,
            quality = Chords.DOMINANT_7
        )

        assertNotNull(triad)
        assertEquals(mapOf(3 to 10, 2 to 9, 1 to 8), triad)
        assertEquals(setOf(0, 4, 7), pitchClasses(triad!!))
    }

    @Test
    fun voicingWithoutAllTriadTonesReturnsNull() {
        // Sus2 on four strings: first three intervals are root, 2nd and 5th,
        // but this voicing has no fifth.
        val result = TriadGroups.triadPositions(
            frets = mapOf(3 to 10, 2 to 9, 1 to 8, 0 to 8),
            tuning = standard,
            rootPc = 0,
            quality = Chords.SUS_2
        )

        assertNull(result)
    }

    private fun pitchClasses(frets: Map<Int, Int>): Set<Int> =
        frets.map { (stringIndex, fret) ->
            Pitch.pitchClass(standard.strings[stringIndex].openMidi + fret)
        }.toSet()
}
