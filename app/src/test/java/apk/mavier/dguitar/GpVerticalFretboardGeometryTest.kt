package apk.mavier.dguitar

import apk.mavier.dguitar.presentation.gp.GpVerticalFretboardGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpVerticalFretboardGeometryTest {

    private val delta = 0.001f

    private fun geometry(stringCount: Int = 6, zoom: Float = 1f) = GpVerticalFretboardGeometry.compute(
        width = 1080,
        height = 600,
        stringCount = stringCount,
        density = 1f,
        fretCount = 22
    )!!

    @Test
    fun sixStringsRunFromLowestOnTheLeftToHighestOnTheRight() {
        val geo = geometry()
        assertEquals(14f, geo.boardLeft, delta)
        assertEquals(1050f, geo.boardRight, delta)
        assertEquals(6, geo.stringXs.size)
        assertEquals(1036f, geo.stringXs.first(), delta)
        assertEquals(28f, geo.stringXs.last(), delta)
        for (index in 1 until geo.stringXs.size) {
            assertTrue(geo.stringXs[index] < geo.stringXs[index - 1])
        }
        assertTrue(geo.stringXs.all { it in geo.boardLeft..geo.boardRight })
    }

    @Test
    fun fretsAdvanceDownwardsAndFollowScrollAndZoom() {
        val geo = geometry()
        assertEquals(34f, geo.nutY(0f), delta)
        assertEquals(34f, geo.wireY(0, 0f, 1f), delta)
        assertTrue(geo.wireY(2, 0f, 1f) > geo.wireY(1, 0f, 1f))
        assertEquals(
            geo.fretHeight(1f),
            geo.wireY(4, 0f, 1f) - geo.wireY(3, 0f, 1f),
            delta
        )
        assertEquals(
            geo.wireY(3, 100f, 1f),
            geo.wireY(3, 0f, 1f) - 100f,
            delta
        )
        assertEquals(
            geo.fretHeight(1f) * 1.5f,
            geo.fretHeight(1.5f),
            delta
        )
        val openY = geo.cellCenterY(0, 0f, 1f)
        val firstFretY = geo.cellCenterY(1, 0f, 1f)
        assertTrue(openY < geo.nutY(0f))
        assertTrue(firstFretY > geo.nutY(0f))
    }

    @Test
    fun scrollIsClampedToTheNeckContent() {
        val geo = geometry()
        assertEquals(0f, geo.clampScroll(-40f, 1f), delta)
        assertEquals(geo.maxScroll(1f), geo.clampScroll(99999f, 1f), delta)
        assertEquals(120f, geo.clampScroll(120f, 1f), delta)
        assertTrue(geo.maxScroll(1.5f) > geo.maxScroll(1f))
    }

    @Test
    fun singleStringIsCenteredAndThicknessGrowsTowardsBassStrings() {
        val single = geometry(stringCount = 1)
        assertEquals((single.boardLeft + single.boardRight) * 0.5f, single.stringXs[0], delta)
        assertEquals(3.5f, single.stringThickness(0, 1f), delta)

        val six = geometry()
        assertTrue(six.stringThickness(0, 1f) < six.stringThickness(5, 1f))
        assertEquals(1.8f, six.stringThickness(0, 1f), delta)
        assertEquals(6f, six.stringThickness(5, 1f), delta)
    }

    @Test
    fun zeroSizedViewsHaveNoGeometryYet() {
        assertNull(GpVerticalFretboardGeometry.compute(0, 1800, 6, 1f, 22))
        assertNull(GpVerticalFretboardGeometry.compute(1080, 0, 6, 1f, 22))
        assertNotNull(geometry())
    }
}
