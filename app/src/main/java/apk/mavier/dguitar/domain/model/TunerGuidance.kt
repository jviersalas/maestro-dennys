package apk.mavier.dguitar.domain.model

import kotlin.math.abs

enum class TunerGuidance {
    TUNE_UP,
    TUNE_DOWN,
    IN_TUNE
}

object TunerGuidanceResolver {

    fun resolve(cents: Double, tolerance: Double = 5.0): TunerGuidance = when {
        abs(cents) <= tolerance -> TunerGuidance.IN_TUNE
        cents < 0.0 -> TunerGuidance.TUNE_UP
        else -> TunerGuidance.TUNE_DOWN
    }
}
