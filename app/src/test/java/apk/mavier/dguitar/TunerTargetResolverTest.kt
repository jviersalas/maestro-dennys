package apk.mavier.dguitar

import apk.mavier.dguitar.domain.model.TunerTargetResolver
import apk.mavier.dguitar.domain.model.Tunings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TunerTargetResolverTest {

    private val standard = Tunings.STANDARD

    @Test
    fun manualStringAlwaysWins() {
        assertEquals(2, TunerTargetResolver.resolve(82.41, standard, selectedStringIndex = 2, null))
    }

    @Test
    fun autoModePicksTheClosestString() {
        assertEquals(5, TunerTargetResolver.resolve(82.41, standard, null, null))
        assertEquals(4, TunerTargetResolver.resolve(110.0, standard, null, null))
    }

    @Test
    fun previousStringIsKeptInsideTheHysteresisBand() {
        val betweenLowEAndA = 95.5
        assertEquals(4, TunerTargetResolver.resolve(betweenLowEAndA, standard, null, null))
        assertEquals(5, TunerTargetResolver.resolve(betweenLowEAndA, standard, null, previousAutoIndex = 5))
    }

    @Test
    fun emptyTuningHasNoTarget() {
        assertNull(TunerTargetResolver.resolve(100.0, Tunings.BASS_4.copy(strings = emptyList()), null, null))
    }

    @Test
    fun secondHarmonicKeepsTheFundamentalString() {
        // 220 Hz is the second harmonic of the A string, not the B string.
        assertEquals(4, TunerTargetResolver.resolve(220.0, standard, null, null))
    }

    @Test
    fun octaveBelowIsFoldedBackToThePlayedString() {
        // 122.14 Hz is one octave below the B string.
        assertEquals(1, TunerTargetResolver.resolve(122.14, standard, null, null))
    }

    @Test
    fun thirdHarmonicOfLowEDoesNotStealTheBString() {
        assertEquals(1, TunerTargetResolver.resolve(246.94, standard, null, null))
        assertEquals(1, TunerTargetResolver.resolve(247.5, standard, null, null))
    }

    @Test
    fun fourthHarmonicOfLowEDoesNotStealTheHighEString() {
        assertEquals(0, TunerTargetResolver.resolve(329.63, standard, null, null))
    }

    @Test
    fun harmonicOfLowEIsFoldedBack() {
        assertEquals(5, TunerTargetResolver.resolve(163.42, standard, null, null))
    }

    @Test
    fun flatBStringIsNotStolenByTheASecondHarmonic() {
        assertEquals(1, TunerTargetResolver.resolve(225.15, standard, null, null))
    }

    @Test
    fun frequenciesBelowTheLowestOpenStringAreIgnored() {
        assertNull(TunerTargetResolver.resolve(36.46, standard, null, null))
    }

    @Test
    fun implausiblyDetunedNotesAreIgnoredInAutoMode() {
        assertNull(TunerTargetResolver.resolve(48.68, standard, null, null))
        assertNull(TunerTargetResolver.resolve(65.4, standard, null, null))
    }
}
