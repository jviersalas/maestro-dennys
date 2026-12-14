package apk.mavier.dguitar.domain.model

import kotlin.math.abs

object TunerTargetResolver {

    const val DEFAULT_HYSTERESIS_CENTS = 20.0

    private const val MAX_HARMONIC = 4
    private const val HARMONIC_TOLERANCE_CENTS = 50.0
    private const val SUBHARMONIC_TOLERANCE_CENTS = 25.0
    // Harmonic matches must beat a direct match by a wide margin: the 3rd
    // harmonic of low E is almost exactly the B string frequency.
    private const val HARMONIC_PENALTY_CENTS = 130.0
    // One octave below a string can also be a harmonic of a lower string
    // (for example 163 Hz is both low E's 2nd harmonic and high E's octave
    // below), so this match is a last resort.
    private const val SUBHARMONIC_PENALTY_CENTS = 150.0
    private const val MAX_AUTO_DEVIATION_CENTS = 260.0

    private data class Candidate(val index: Int, val score: Double)

    fun resolve(
        frequency: Double,
        tuning: Tuning,
        selectedStringIndex: Int?,
        previousAutoIndex: Int?,
        hysteresisCents: Double = DEFAULT_HYSTERESIS_CENTS
    ): Int? {
        selectedStringIndex?.let { return it }
        val strings = tuning.strings
        if (strings.isEmpty()) return null

        // A note far below the lowest open string cannot be an open string;
        // it is usually a subharmonic or noise floor artifact.
        val lowestFrequency = strings.minOf { Pitch.frequency(it.openMidi) }
        if (frequency <= 0.0 || frequency < lowestFrequency / 2.0) return null

        var best: Candidate? = null
        for (index in strings.indices) {
            val candidate = candidateFor(index, frequency, strings[index].openMidi) ?: continue
            if (best == null || candidate.score < best!!.score) {
                best = candidate
            }
        }
        val bestCandidate = best ?: return null

        val previous = previousAutoIndex
        if (previous != null &&
            previous != bestCandidate.index &&
            previous in strings.indices
        ) {
            val previousCandidate = candidateFor(
                previous,
                frequency,
                strings[previous].openMidi
            )
            if (previousCandidate != null &&
                previousCandidate.score < bestCandidate.score + hysteresisCents
            ) {
                return previous
            }
        }
        return bestCandidate.index
    }

    private fun candidateFor(
        index: Int,
        frequency: Double,
        openMidi: Int
    ): Candidate? {
        val target = Pitch.frequency(openMidi)
        var best: Candidate? = null

        fun consider(cents: Double, penalty: Double) {
            val deviation = abs(cents)
            if (deviation > MAX_AUTO_DEVIATION_CENTS) return
            val candidate = Candidate(index, deviation + penalty)
            if (best == null || candidate.score < best!!.score) {
                best = candidate
            }
        }

        consider(TunerMath.centsBetween(frequency, target), 0.0)

        // The detector may lock onto a harmonic of the played string
        // (2×, 3×, 4×). Fold it back down before comparing.
        for (harmonic in 2..MAX_HARMONIC) {
            val cents = TunerMath.centsBetween(frequency / harmonic, target)
            if (abs(cents) <= HARMONIC_TOLERANCE_CENTS) {
                consider(cents, HARMONIC_PENALTY_CENTS)
            }
        }

        // The detector may also lock one octave below the played string.
        // A tight tolerance keeps this from stealing other strings.
        val octaveCents = TunerMath.centsBetween(frequency * 2.0, target)
        if (abs(octaveCents) <= SUBHARMONIC_TOLERANCE_CENTS) {
            consider(octaveCents, SUBHARMONIC_PENALTY_CENTS)
        }

        return best
    }
}
