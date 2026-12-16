package apk.mavier.dguitar.domain.model

/**
 * Keeps the displayed string stable: a new target is only accepted after it
 * has been detected in [requiredBlocks] consecutive readings. Brief harmonic
 * or attack transients therefore cannot make the tuner jump.
 */
class TunerTargetLock(private val requiredBlocks: Int = 2) {

    var current: Int? = null
        private set

    private var pending: Int? = null
    private var pendingCount = 0

    fun reset() {
        current = null
        pending = null
        pendingCount = 0
    }

    /**
     * Returns the confirmed target, or null while a new target is still being
     * confirmed.
     */
    fun confirm(candidate: Int): Int? {
        val active = current
        if (active == null) {
            countCandidate(candidate)
            if (pendingCount < requiredBlocks) return null
            current = candidate
            clearPending()
            return candidate
        }
        if (candidate == active) {
            clearPending()
            return active
        }

        countCandidate(candidate)
        if (pendingCount < requiredBlocks) return null
        current = candidate
        clearPending()
        return candidate
    }

    private fun countCandidate(candidate: Int) {
        if (pending == candidate) {
            pendingCount++
        } else {
            pending = candidate
            pendingCount = 1
        }
    }

    private fun clearPending() {
        pending = null
        pendingCount = 0
    }
}
