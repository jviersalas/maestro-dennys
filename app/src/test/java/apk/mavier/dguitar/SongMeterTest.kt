package apk.mavier.dguitar

import apk.mavier.dguitar.domain.model.SongMeter
import org.junit.Assert.assertEquals
import org.junit.Test

class SongMeterTest {

    @Test
    fun sixteenthGridFillsTheWholeBar() {
        SongMeter.values().forEach { meter ->
            val step = meter.sixteenthStepMs(120)
            val bar = meter.sixteenthsPerBar * step
            assertEquals(
                "${meter.label}: la rejilla no llena el compás",
                meter.barDurationMs(120),
                bar,
                0.0001
            )
        }
    }

    @Test
    fun fourFourUsesQuarterNotePulses() {
        assertEquals(4, SongMeter.FOUR_FOUR.beatsPerBar)
        assertEquals(16, SongMeter.FOUR_FOUR.sixteenthsPerBar)
        assertEquals(125.0, SongMeter.FOUR_FOUR.sixteenthStepMs(120), 0.0001)
        assertEquals(2_000.0, SongMeter.FOUR_FOUR.barDurationMs(120), 0.0001)
    }

    @Test
    fun threeFourKeepsSixteenthNoteGrid() {
        assertEquals(3, SongMeter.THREE_FOUR.beatsPerBar)
        assertEquals(12, SongMeter.THREE_FOUR.sixteenthsPerBar)
        assertEquals(125.0, SongMeter.THREE_FOUR.sixteenthStepMs(120), 0.0001)
        assertEquals(1_500.0, SongMeter.THREE_FOUR.barDurationMs(120), 0.0001)
    }

    @Test
    fun sixEightPulsesAreEighthNotes() {
        assertEquals(6, SongMeter.SIX_EIGHT.beatsPerBar)
        assertEquals(12, SongMeter.SIX_EIGHT.sixteenthsPerBar)
        assertEquals(250.0, SongMeter.SIX_EIGHT.sixteenthStepMs(120), 0.0001)
        assertEquals(3_000.0, SongMeter.SIX_EIGHT.barDurationMs(120), 0.0001)
    }

    @Test
    fun unknownMeterNamesFallBackToFourFour() {
        assertEquals(SongMeter.FOUR_FOUR, SongMeter.fromName(null))
        assertEquals(SongMeter.FOUR_FOUR, SongMeter.fromName("NO_EXISTE"))
    }
}
