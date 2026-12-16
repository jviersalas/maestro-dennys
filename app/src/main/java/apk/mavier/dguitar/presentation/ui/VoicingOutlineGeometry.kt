package apk.mavier.dguitar.presentation.ui

/**
 * Tight outline around a chord voicing: the convex hull of its note centers
 * plus the radius that expands each vertex to hug the note markers.
 */
data class VoicingOutline(
    val hull: List<Pair<Float, Float>>,
    val radius: Float
)

/**
 * Computes the shape of the union of a voicing's notes. It works for any
 * number of notes (triads on three strings or four-note voicings on four
 * strings) and returns the convex hull of the note centers plus the expanded
 * radius, so the outline stays close to the notes instead of leaving empty
 * corners.
 */
object VoicingOutlineGeometry {

    private const val EPSILON = 0.0001f

    fun forPoints(
        points: List<Pair<Float, Float>>,
        radius: Float
    ): VoicingOutline? {
        if (points.isEmpty()) return null
        val distinct = points.distinct()
        val hull = when {
            distinct.size <= 2 -> orient(distinct)
            else -> orient(convexHull(distinct))
        }
        return VoicingOutline(
            hull = hull,
            radius = radius.coerceAtLeast(0f)
        )
    }

    private fun convexHull(points: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        val sorted = points.sortedWith(
            compareBy<Pair<Float, Float>> { it.first }.thenBy { it.second }
        )
        val lower = ArrayList<Pair<Float, Float>>()
        for (point in sorted) {
            while (lower.size >= 2 &&
                cross(lower[lower.size - 2], lower[lower.size - 1], point) <= EPSILON
            ) {
                lower.removeAt(lower.lastIndex)
            }
            lower.add(point)
        }
        val upper = ArrayList<Pair<Float, Float>>()
        for (point in sorted.asReversed()) {
            while (upper.size >= 2 &&
                cross(upper[upper.size - 2], upper[upper.size - 1], point) <= EPSILON
            ) {
                upper.removeAt(upper.lastIndex)
            }
            upper.add(point)
        }
        lower.removeAt(lower.lastIndex)
        upper.removeAt(upper.lastIndex)
        return lower + upper
    }

    /** Ensures a positive signed area so outward normals are consistent in the view. */
    private fun orient(hull: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        if (hull.size < 3) return hull
        var area = 0f
        for (i in hull.indices) {
            val current = hull[i]
            val next = hull[(i + 1) % hull.size]
            area += current.first * next.second - next.first * current.second
        }
        return if (area < 0f) hull.asReversed() else hull
    }

    private fun cross(
        origin: Pair<Float, Float>,
        a: Pair<Float, Float>,
        b: Pair<Float, Float>
    ): Float =
        (a.first - origin.first) * (b.second - origin.second) -
            (a.second - origin.second) * (b.first - origin.first)
}
