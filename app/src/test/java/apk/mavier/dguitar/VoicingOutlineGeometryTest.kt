package apk.mavier.dguitar

import apk.mavier.dguitar.presentation.ui.VoicingOutlineGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicingOutlineGeometryTest {

    @Test
    fun triangleReturnsItsThreeHullVerticesWithRequestedRadius() {
        val points = listOf(100f to 100f, 180f to 100f, 140f to 170f)
        val outline = VoicingOutlineGeometry.forPoints(points, radius = 23.5f)

        assertNotNull(outline)
        val o = outline!!
        assertEquals(3, o.hull.size)
        assertEquals(23.5f, o.radius, 0.01f)
        assertTrue(o.hull.containsAll(points))
    }

    @Test
    fun fourNoteVoicingKeepsItsQuadrilateralHull() {
        val points = listOf(
            100f to 100f,
            180f to 100f,
            200f to 170f,
            130f to 190f
        )
        val outline = VoicingOutlineGeometry.forPoints(points, radius = 20f)

        assertNotNull(outline)
        assertEquals(4, outline!!.hull.size)
        assertTrue(outline.hull.containsAll(points))
    }

    @Test
    fun interiorPointIsDroppedFromTheHull() {
        val hullCornerA = 0f to 0f
        val hullCornerB = 200f to 0f
        val hullCornerC = 100f to 200f
        val interior = 100f to 60f
        val outline = VoicingOutlineGeometry.forPoints(
            listOf(hullCornerA, hullCornerB, hullCornerC, interior),
            radius = 10f
        )

        assertNotNull(outline)
        assertEquals(listOf(hullCornerA, hullCornerB, hullCornerC).toSet(), outline!!.hull.toSet())
    }

    @Test
    fun collinearVoicingCollapsesToItsTwoEndpointCapsule() {
        val outline = VoicingOutlineGeometry.forPoints(
            points = listOf(100f to 100f, 140f to 100f, 180f to 100f),
            radius = 18f
        )

        assertNotNull(outline)
        assertEquals(listOf(100f to 100f, 180f to 100f), outline!!.hull)
    }

    @Test
    fun hullHasPositiveSignedAreaSoNormalsPointOutward() {
        val points = listOf(0f to 50f, 100f to 0f, 20f to 0f)
        val outline = VoicingOutlineGeometry.forPoints(points, radius = 12f)

        assertNotNull(outline)
        val hull = outline!!.hull
        var area = 0f
        for (i in hull.indices) {
            val current = hull[i]
            val next = hull[(i + 1) % hull.size]
            area += current.first * next.second - next.first * current.second
        }
        assertTrue(area > 0f)
    }

    @Test
    fun emptyInputReturnsNull() {
        assertEquals(null, VoicingOutlineGeometry.forPoints(emptyList(), 10f))
    }
}
