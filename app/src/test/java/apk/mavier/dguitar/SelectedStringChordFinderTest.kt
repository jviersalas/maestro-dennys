package apk.mavier.dguitar

import apk.mavier.dguitar.domain.model.Chords
import apk.mavier.dguitar.domain.model.Pitch
import apk.mavier.dguitar.domain.model.SelectedStringChordFinder
import apk.mavier.dguitar.domain.model.Tunings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectedStringChordFinderTest {

    private val standard = Tunings.STANDARD

    @Test
    fun majorOnDgbFollowsTheReferenceOneFingerChart() {
        for (rootPc in 0..11) {
            val voicing = SelectedStringChordFinder.voicings(
                tuning = standard,
                rootPc = rootPc,
                quality = Chords.MAJOR,
                activeStrings = SelectedStringChordFinder.DGB
            ).firstOrNull { it.isOneFinger }

            val expectedFret = (rootPc - 7 + 12) % 12
            assertNotNull("missing one-finger voicing for root $rootPc", voicing)
            assertEquals(expectedFret, voicing!!.lowestFret)
            assertTrue(voicing.frets.values.all { it == expectedFret })
        }
    }

    @Test
    fun minorOnGbeFollowsTheReferenceOneFingerChart() {
        for (rootPc in 0..11) {
            val voicing = SelectedStringChordFinder.voicings(
                tuning = standard,
                rootPc = rootPc,
                quality = Chords.MINOR,
                activeStrings = SelectedStringChordFinder.FIRST_THREE
            ).firstOrNull { it.isOneFinger }

            val expectedFret = (rootPc - 4 + 12) % 12
            assertNotNull("missing one-finger voicing for root $rootPc", voicing)
            assertEquals(expectedFret, voicing!!.lowestFret)
            assertTrue(voicing.frets.values.all { it == expectedFret })
        }
    }

    @Test
    fun everyVoicingUsesOnlyTheSelectedStringsAndChordTones() {
        for (chordQuality in Chords.all) {
            for (rootPc in 0..11) {
                val voicings = SelectedStringChordFinder.voicings(
                    tuning = standard,
                    rootPc = rootPc,
                    quality = chordQuality,
                    activeStrings = SelectedStringChordFinder.FIRST_THREE
                )
                val chordPitchClasses = chordQuality.pitchClasses(rootPc)
                val characteristicSemitone = chordQuality.intervals
                    .map { Pitch.pitchClass(it) }
                    .firstOrNull { it != 0 }
                    ?: 0
                val characteristicPc = Pitch.pitchClass(rootPc + characteristicSemitone)

                for (voicing in voicings) {
                    assertEquals(
                        SelectedStringChordFinder.FIRST_THREE,
                        voicing.frets.keys
                    )
                    val lowest = voicing.frets.values.minOrNull() ?: 0
                    val highest = voicing.frets.values.maxOrNull() ?: 0
                    assertTrue(
                        highest - lowest <= SelectedStringChordFinder.MAX_FRET_DISTANCE
                    )

                    val pitchClasses = voicing.frets.map { (stringIndex, fret) ->
                        Pitch.pitchClass(standard.strings[stringIndex].openMidi + fret)
                    }
                    assertTrue(pitchClasses.all { it in chordPitchClasses })
                    assertTrue(Pitch.pitchClass(rootPc) in pitchClasses)
                    assertTrue(characteristicPc in pitchClasses)
                    if (chordPitchClasses.size >= 3) {
                        assertTrue(pitchClasses.distinct().size >= 3)
                    }
                }
            }
        }
    }

    @Test
    fun twoStringVoicingKeepsRootAndThird() {
        val gMajor = SelectedStringChordFinder.voicings(
            tuning = standard,
            rootPc = 7,
            quality = Chords.MAJOR,
            activeStrings = setOf(1, 2)
        ).firstOrNull { it.frets == mapOf(2 to 0, 1 to 0) }

        assertNotNull(gMajor)
        assertTrue(gMajor!!.isOpen)
        assertTrue(gMajor.isOneFinger)
        assertEquals(listOf(2 to 0, 1 to 0), gMajor.positionsLowToHigh)

        val cMajor = SelectedStringChordFinder.voicings(
            tuning = standard,
            rootPc = 0,
            quality = Chords.MAJOR,
            activeStrings = setOf(0, 1)
        ).firstOrNull { it.frets == mapOf(1 to 1, 0 to 0) }

        assertNotNull(cMajor)
        assertFalse(cMajor!!.isOpen)
        assertTrue(cMajor.isOneFinger)
    }

    @Test
    fun twoStringVoicingsAlwaysContainTheCharacteristicTone() {
        for (chordQuality in Chords.all) {
            val characteristicSemitone = chordQuality.intervals
                .map { Pitch.pitchClass(it) }
                .firstOrNull { it != 0 }
                ?: 0
            for (rootPc in 0..11) {
                val characteristicPc = Pitch.pitchClass(rootPc + characteristicSemitone)
                val voicings = SelectedStringChordFinder.voicings(
                    tuning = standard,
                    rootPc = rootPc,
                    quality = chordQuality,
                    activeStrings = setOf(1, 2)
                )
                for (voicing in voicings) {
                    val pitchClasses = voicing.frets.map { (stringIndex, fret) ->
                        Pitch.pitchClass(standard.strings[stringIndex].openMidi + fret)
                    }
                    assertTrue(Pitch.pitchClass(rootPc) in pitchClasses)
                    assertTrue(characteristicPc in pitchClasses)
                    assertEquals(2, pitchClasses.distinct().size)
                }
            }
        }
    }

    @Test
    fun openShapesAreOneFingerAndHaveNoBarre() {
        val gMajor = SelectedStringChordFinder.voicings(
            tuning = standard,
            rootPc = 7,
            quality = Chords.MAJOR,
            activeStrings = SelectedStringChordFinder.DGB
        ).firstOrNull { it.isOpen }

        assertNotNull(gMajor)
        assertTrue(gMajor!!.isOneFinger)
        assertNull(gMajor.barreFret)
        assertEquals(0, gMajor.lowestFret)
    }

    @Test
    fun barreShapesAreMarkedAsOneFinger() {
        val aMajor = SelectedStringChordFinder.voicings(
            tuning = standard,
            rootPc = 9,
            quality = Chords.MAJOR,
            activeStrings = SelectedStringChordFinder.DGB
        ).first { it.frets.values.all { fret -> fret == 2 } }

        assertFalse(aMajor.isOpen)
        assertTrue(aMajor.isOneFinger)
        assertEquals(2, aMajor.barreFret)
    }

    @Test
    fun twoFrettedStringsWithAnOpenStringBetweenThemAreNotABarre() {
        val cMinor = SelectedStringChordFinder.voicings(
            tuning = standard,
            rootPc = 0,
            quality = Chords.MINOR,
            activeStrings = SelectedStringChordFinder.DGB
        ).firstOrNull {
            it.frets == mapOf(3 to 1, 2 to 0, 1 to 1)
        }

        assertNotNull(cMinor)
        assertFalse(cMinor!!.isOneFinger)
        assertNull(cMinor.barreFret)
    }

    @Test
    fun invalidStringSetsReturnNoVoicings() {
        assertTrue(
            SelectedStringChordFinder.voicings(
                tuning = standard,
                rootPc = 0,
                quality = Chords.MAJOR,
                activeStrings = setOf(0)
            ).isEmpty()
        )
        assertTrue(
            SelectedStringChordFinder.voicings(
                tuning = standard,
                rootPc = 0,
                quality = Chords.MAJOR,
                activeStrings = setOf(0, 1, 99)
            ).isEmpty()
        )
        assertTrue(
            SelectedStringChordFinder.voicings(
                tuning = standard,
                rootPc = 0,
                quality = Chords.MAJOR,
                activeStrings = setOf(0, 1, 2, 3, 4, 5, 6)
            ).isEmpty()
        )
    }

    @Test
    fun fourFiveAndSixStringVoicingsUseEverySelectedString() {
        val selections = listOf(
            setOf(0, 1, 2, 3),
            setOf(0, 1, 2, 3, 4),
            setOf(0, 1, 2, 3, 4, 5)
        )
        for (selection in selections) {
            val voicings = SelectedStringChordFinder.voicings(
                tuning = standard,
                rootPc = 0,
                quality = Chords.MAJOR,
                activeStrings = selection
            )
            assertTrue("missing voicings for $selection", voicings.isNotEmpty())
            for (voicing in voicings) {
                assertEquals(selection, voicing.frets.keys)
                val highest = voicing.frets.values.maxOrNull() ?: 0
                val lowest = voicing.frets.values.minOrNull() ?: 0
                assertTrue(highest - lowest <= SelectedStringChordFinder.MAX_FRET_DISTANCE)
                assertTrue(voicing.distinctNotes >= 3)
            }
        }
    }

    @Test
    fun extendedChordKeepsItsExtraTonesOnMoreStrings() {
        val voicings = SelectedStringChordFinder.voicings(
            tuning = standard,
            rootPc = 0,
            quality = Chords.MAJOR_9,
            activeStrings = setOf(0, 1, 2, 3, 4, 5)
        )
        assertTrue(voicings.isNotEmpty())
        assertTrue(voicings.any { it.distinctNotes >= 4 })
        assertTrue(voicings.all { it.frets.keys == setOf(0, 1, 2, 3, 4, 5) })
    }

    @Test
    fun richerVoicingsComeFirst() {
        val voicings = SelectedStringChordFinder.voicings(
            tuning = standard,
            rootPc = 0,
            quality = Chords.MAJOR_9,
            activeStrings = setOf(0, 1, 2, 3, 4, 5)
        )
        val first = voicings.first()
        assertTrue(first.distinctNotes >= 4)
    }
}
