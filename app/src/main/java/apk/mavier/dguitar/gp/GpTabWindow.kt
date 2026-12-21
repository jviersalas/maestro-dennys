package apk.mavier.dguitar.gp

/**
 * Chooses the small group of bars shown side by side in the tab strip.
 * The window follows the current bar, one bar at a time, and keeps two bars
 * visible at the end of the song by showing the previous and last bars.
 */
object GpTabWindow {

    const val DEFAULT_SIZE = 2

    fun barsForWindow(
        barCount: Int,
        currentBarIndex: Int,
        windowSize: Int = DEFAULT_SIZE
    ): List<Int> {
        if (barCount <= 0 || windowSize <= 0) return emptyList()
        if (barCount <= windowSize) return (0 until barCount).toList()
        val current = currentBarIndex.coerceIn(0, barCount - 1)
        val start = current.coerceAtMost(barCount - windowSize)
        return (start until start + windowSize).toList()
    }
}
