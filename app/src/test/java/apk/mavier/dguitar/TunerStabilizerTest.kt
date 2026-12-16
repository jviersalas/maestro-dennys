package apk.mavier.dguitar

import apk.mavier.dguitar.domain.model.TunerCentsSmoother
import apk.mavier.dguitar.domain.model.TunerTargetLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TunerStabilizerTest {

    @Test
    fun targetNeedsTwoConsecutiveReadings() {
        val lock = TunerTargetLock(requiredBlocks = 2)
        assertNull(lock.confirm(4))
        assertEquals(4, lock.confirm(4))
        assertEquals(4, lock.current)
    }

    @Test
    fun singleTransientCannotChangeTheString() {
        val lock = TunerTargetLock(requiredBlocks = 2)
        assertEquals(5, lock.confirm(5) ?: lock.confirm(5))
        assertNull(lock.confirm(4))
        assertEquals(5, lock.current)
        assertEquals(5, lock.confirm(5))
    }

    @Test
    fun sustainedChangeSwitchesTheString() {
        val lock = TunerTargetLock(requiredBlocks = 2)
        lock.confirm(5)
        lock.confirm(5)
        assertNull(lock.confirm(4))
        assertEquals(4, lock.confirm(4))
        assertEquals(4, lock.current)
    }

    @Test
    fun resetClearsTheLock() {
        val lock = TunerTargetLock(requiredBlocks = 1)
        assertEquals(2, lock.confirm(2))
        lock.reset()
        assertNull(lock.current)
    }

    @Test
    fun centsStartAtTheFirstReading() {
        val smoother = TunerCentsSmoother()
        assertEquals(-15.0, smoother.update(5, -15.0), 0.001)
    }

    @Test
    fun singleCentsOutlierIsIgnored() {
        val smoother = TunerCentsSmoother()
        smoother.update(5, -15.0)
        smoother.update(5, -16.0)
        val smoothed = smoother.update(5, -160.0)
        assertTrue("expected smoothed near -15 but was $smoothed", abs(smoothed + 15.0) < 5.0)
    }

    @Test
    fun changingStringResetsTheSmoothing() {
        val smoother = TunerCentsSmoother()
        smoother.update(5, -15.0)
        smoother.update(5, -15.0)
        assertEquals(-30.0, smoother.update(4, -30.0), 0.001)
    }

    private fun abs(value: Double): Double = kotlin.math.abs(value)
}
