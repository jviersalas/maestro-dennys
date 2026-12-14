package apk.mavier.dguitar

import apk.mavier.dguitar.domain.model.CagedPatternOccurrence
import apk.mavier.dguitar.domain.model.ScalePatternOutline
import apk.mavier.dguitar.domain.model.Scales
import apk.mavier.dguitar.domain.model.Tunings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScalePatternOutlineTest {

    @Test
    fun cMajorFirstPatternBoundsPerString() {
        val bounds = ScalePatternOutline.bounds(
            tuning = Tunings.STANDARD,
            rootPc = 0,
            scale = Scales.MAJOR,
            occurrence = CagedPatternOccurrence(1, 0, 4),
            maxFret = 22
        )
        assertEquals(
            listOf(1 to 3, 1 to 3, 2 to 4, 2 to 3, 2 to 3, 1 to 3),
            bounds.map { it.minFret to it.maxFret }
        )
        assertEquals(listOf(0, 1, 2, 3, 4, 5), bounds.map { it.stringIndex })
        assertTrue(bounds.all { it.minFret >= 1 })
    }

    @Test
    fun openStringsAreIgnoredAndRangeStartsAtFretOne() {
        val bounds = ScalePatternOutline.bounds(
            tuning = Tunings.STANDARD,
            rootPc = 4,
            scale = Scales.NATURAL_MINOR,
            occurrence = CagedPatternOccurrence(1, 0, 4),
            maxFret = 22
        )
        assertTrue(bounds.all { it.minFret >= 1 })
        assertTrue(bounds.isNotEmpty())
    }

    @Test
    fun maxFretClampsThePatternWindow() {
        val bounds = ScalePatternOutline.bounds(
            tuning = Tunings.STANDARD,
            rootPc = 0,
            scale = Scales.MAJOR,
            occurrence = CagedPatternOccurrence(1, 12, 16),
            maxFret = 13
        )
        assertTrue(bounds.isNotEmpty())
        assertTrue(bounds.all { it.minFret >= 12 && it.maxFret <= 13 })
    }

    @Test
    fun emptyWhenOccurrenceIsOutsideTheFretLimit() {
        val bounds = ScalePatternOutline.bounds(
            tuning = Tunings.STANDARD,
            rootPc = 0,
            scale = Scales.MAJOR,
            occurrence = CagedPatternOccurrence(1, 12, 16),
            maxFret = 10
        )
        assertTrue(bounds.isEmpty())
    }
}
