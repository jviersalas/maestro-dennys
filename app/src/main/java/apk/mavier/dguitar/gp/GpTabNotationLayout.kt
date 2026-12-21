package apk.mavier.dguitar.gp

import kotlin.math.max
import kotlin.math.min

/**
 * Pure helpers that lay out the notes of one bar inside the two-bar tab strip.
 * They are kept out of the Android view so the spacing rules can be unit tested.
 */
object GpTabNotationLayout {

    data class OnsetColumn(val startMs: Long, val notes: List<GpNote>)

    fun columns(notes: List<GpNote>): List<OnsetColumn> =
        notes
            .sortedWith(compareBy<GpNote> { it.startMs }.thenBy { it.stringIndex })
            .groupBy { it.startMs }
            .map { (startMs, grouped) -> OnsetColumn(startMs, grouped) }

    /**
     * Places each onset proportionally to its time inside the bar, then pushes
     * columns apart just enough to keep the fret numbers readable. When the bar
     * is very dense the gap shrinks so every note still fits between [left] and
     * [right].
     */
    fun xPositions(
        bar: GpBar,
        startTimesMs: List<Long>,
        left: Float,
        right: Float,
        minGap: Float
    ): List<Float> {
        if (startTimesMs.isEmpty()) return emptyList()
        val span = (right - left).coerceAtLeast(0f)
        val duration = (bar.endMs - bar.startMs).coerceAtLeast(1L)
        val raw = startTimesMs.map { startMs ->
            val fraction = ((startMs - bar.startMs).toFloat() / duration).coerceIn(0f, 1f)
            left + span * fraction
        }
        if (raw.size == 1) return listOf(raw[0].coerceIn(left, right))

        val gap = minGap.coerceAtMost(span / (raw.size - 1)).coerceAtLeast(0f)
        val positions = FloatArray(raw.size)
        positions[0] = raw[0].coerceIn(left, right)
        for (index in 1 until raw.size) {
            positions[index] = max(raw[index], positions[index - 1] + gap)
        }
        if (positions.last() > right) {
            positions[positions.lastIndex] = right
            for (index in positions.lastIndex - 1 downTo 0) {
                positions[index] = min(positions[index], positions[index + 1] - gap)
            }
        }
        return positions.toList()
    }
}
