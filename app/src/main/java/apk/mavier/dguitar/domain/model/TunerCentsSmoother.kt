package apk.mavier.dguitar.domain.model

/**
 * Smooths the cents reading with a short median window before applying an
 * exponential average. Working in cents (instead of Hz) keeps octave and
 * harmonic jumps from producing meaningless intermediate readings.
 */
class TunerCentsSmoother(
    private val historySize: Int = 3,
    private val medianWeight: Double = 0.55
) {

    private var targetIndex: Int? = null
    private var smoothed: Double? = null
    private val history = ArrayDeque<Double>()

    fun reset() {
        targetIndex = null
        smoothed = null
        history.clear()
    }

    fun update(targetIndex: Int, rawCents: Double): Double {
        if (this.targetIndex != targetIndex) {
            this.targetIndex = targetIndex
            history.clear()
            history.addLast(rawCents)
            smoothed = rawCents
            return rawCents
        }

        history.addLast(rawCents)
        while (history.size > historySize) history.removeFirst()
        val median = median(history)
        val previous = smoothed
        val next = if (previous == null) {
            median
        } else {
            previous * (1.0 - medianWeight) + median * medianWeight
        }
        smoothed = next
        return next
    }

    private fun median(values: Collection<Double>): Double {
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 0) {
            (sorted[middle - 1] + sorted[middle]) / 2.0
        } else {
            sorted[middle]
        }
    }
}
