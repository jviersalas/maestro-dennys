package apk.mavier.dguitar

import apk.mavier.dguitar.domain.model.TunerGuidance
import apk.mavier.dguitar.domain.model.TunerGuidanceResolver
import org.junit.Assert.assertEquals
import org.junit.Test

class TunerGuidanceTest {

    @Test
    fun flatNotesAskToTuneUp() {
        assertEquals(TunerGuidance.TUNE_UP, TunerGuidanceResolver.resolve(-6.0))
        assertEquals(TunerGuidance.TUNE_UP, TunerGuidanceResolver.resolve(-70.0))
    }

    @Test
    fun sharpNotesAskToTuneDown() {
        assertEquals(TunerGuidance.TUNE_DOWN, TunerGuidanceResolver.resolve(6.0))
        assertEquals(TunerGuidance.TUNE_DOWN, TunerGuidanceResolver.resolve(70.0))
    }

    @Test
    fun insideToleranceCountsAsInTune() {
        assertEquals(TunerGuidance.IN_TUNE, TunerGuidanceResolver.resolve(0.0))
        assertEquals(TunerGuidance.IN_TUNE, TunerGuidanceResolver.resolve(-5.0))
        assertEquals(TunerGuidance.IN_TUNE, TunerGuidanceResolver.resolve(5.0))
    }
}
