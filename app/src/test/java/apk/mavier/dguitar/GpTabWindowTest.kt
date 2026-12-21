package apk.mavier.dguitar

import apk.mavier.dguitar.gp.GpTabWindow
import org.junit.Assert.assertEquals
import org.junit.Test

class GpTabWindowTest {

    @Test
    fun firstBarShowsCurrentAndNext() {
        assertEquals(listOf(0, 1), GpTabWindow.barsForWindow(10, 0))
    }

    @Test
    fun middleBarAdvancesOneBarAtATime() {
        assertEquals(listOf(4, 5), GpTabWindow.barsForWindow(10, 4))
        assertEquals(listOf(8, 9), GpTabWindow.barsForWindow(10, 8))
    }

    @Test
    fun lastBarKeepsTwoBarsVisibleWithThePreviousOne() {
        assertEquals(listOf(8, 9), GpTabWindow.barsForWindow(10, 9))
    }

    @Test
    fun shortSongsShowAllTheirBars() {
        assertEquals(listOf(0), GpTabWindow.barsForWindow(1, 0))
        assertEquals(listOf(0, 1), GpTabWindow.barsForWindow(2, 1))
        assertEquals(emptyList<Int>(), GpTabWindow.barsForWindow(0, 3))
    }

    @Test
    fun indexIsClampedAndWindowSizeIsRespected() {
        assertEquals(listOf(0, 1), GpTabWindow.barsForWindow(6, -4))
        assertEquals(listOf(4, 5), GpTabWindow.barsForWindow(6, 99))
        assertEquals(listOf(3), GpTabWindow.barsForWindow(6, 3, windowSize = 1))
        assertEquals(emptyList<Int>(), GpTabWindow.barsForWindow(6, 3, windowSize = 0))
    }
}
