package apk.mavier.dguitar.domain.model

enum class RecommendationKind { DIATONIC, SCALE_FIT, BLUES }

data class ChordRecommendation(
    val rootPc: Int,
    val quality: ChordQuality,
    val degreeLabel: String,
    val fit: Int,
    val toneCount: Int,
    val kind: RecommendationKind
)

/**
 * Recommends chords for the scale selected in the improvisation module.
 *
 * Heptatonic scales use their diatonic chords. Pentatonic and other short
 * scales use a compatible heptatonic parent and keep the chords whose roots
 * belong to the selected scale. Blues scales get the idiomatic I7-IV7-V7 set.
 * Anything else falls back to a small fit score. The UI never needs to know
 * which rule produced a recommendation.
 */
object ScaleChordRecommendations {

    private val ROMAN = arrayOf("I", "II", "III", "IV", "V", "VI", "VII")

    fun recommendations(
        scale: ScaleMode,
        rootPc: Int,
        max: Int = 7
    ): List<ChordRecommendation> {
        val normalizedRoot = Pitch.pitchClass(rootPc)
        if (scale.name.contains("blues", ignoreCase = true)) {
            return bluesRecommendations(scale, normalizedRoot)
        }
        if (scale.intervals.size == 7) {
            return diatonicRecommendations(scale, normalizedRoot, max)
        }

        val parent = compatibleHeptatonic(scale, normalizedRoot)
        return if (parent != null) {
            compatibleRecommendations(scale, parent, normalizedRoot, max)
        } else {
            scoredRecommendations(scale, normalizedRoot, max)
        }
    }

    private fun diatonicRecommendations(
        scale: ScaleMode,
        rootPc: Int,
        max: Int
    ): List<ChordRecommendation> =
        HarmonicCircle.chords(scale, rootPc, sevenths = false)
            .take(max)
            .map { chord ->
                val toneCount = chord.quality.intervals.distinct().size
                ChordRecommendation(
                    rootPc = chord.rootPc,
                    quality = chord.quality,
                    degreeLabel = romanFor(chord.degree, chord.quality),
                    fit = toneCount,
                    toneCount = toneCount,
                    kind = RecommendationKind.DIATONIC
                )
            }

    private fun compatibleHeptatonic(scale: ScaleMode, rootPc: Int): ScaleMode? {
        val scalePitchClasses = scale.pitchClasses(rootPc)
        return Scales.all.firstOrNull { candidate ->
            candidate.intervals.size == 7 &&
                scalePitchClasses.all { pitchClass ->
                    pitchClass in candidate.pitchClasses(rootPc)
                }
        }
    }

    private fun compatibleRecommendations(
        scale: ScaleMode,
        parent: ScaleMode,
        rootPc: Int,
        max: Int
    ): List<ChordRecommendation> {
        val scalePitchClasses = scale.pitchClasses(rootPc)
        return HarmonicCircle.chords(parent, rootPc, sevenths = false)
            .mapNotNull { chord ->
                val degree = scale.degreeOf(rootPc, chord.rootPc)
                if (degree <= 0) return@mapNotNull null
                val toneCount = chord.quality.intervals.distinct().size
                ChordRecommendation(
                    rootPc = chord.rootPc,
                    quality = chord.quality,
                    degreeLabel = scale.degreeName(degree),
                    fit = fitCount(chord.rootPc, chord.quality, scalePitchClasses),
                    toneCount = toneCount,
                    kind = RecommendationKind.SCALE_FIT
                )
            }
            .sortedWith(
                compareByDescending<ChordRecommendation> { it.fit }
                    .thenBy { selectedDegreeOrder(scale, rootPc, it.rootPc) }
            )
            .take(max)
    }

    private fun scoredRecommendations(
        scale: ScaleMode,
        rootPc: Int,
        max: Int
    ): List<ChordRecommendation> {
        val scalePitchClasses = scale.pitchClasses(rootPc)
        return scale.intervals.indices.mapNotNull { index ->
            val chordRoot = Pitch.pitchClass(rootPc + scale.intervals[index])
            val majorFit = fitCount(chordRoot, Chords.MAJOR, scalePitchClasses)
            val minorFit = fitCount(chordRoot, Chords.MINOR, scalePitchClasses)
            val quality = when {
                majorFit > minorFit -> Chords.MAJOR
                minorFit > majorFit -> Chords.MINOR
                Pitch.pitchClass(chordRoot + 3) in scalePitchClasses -> Chords.MINOR
                else -> Chords.MAJOR
            }
            val fit = maxOf(majorFit, minorFit)
            if (fit < 2) return@mapNotNull null
            ChordRecommendation(
                rootPc = chordRoot,
                quality = quality,
                degreeLabel = scale.degreeName(index + 1),
                fit = fit,
                toneCount = quality.intervals.distinct().size,
                kind = RecommendationKind.SCALE_FIT
            )
        }
            .sortedWith(
                compareByDescending<ChordRecommendation> { it.fit }
                    .thenBy { selectedDegreeOrder(scale, rootPc, it.rootPc) }
            )
            .take(max)
    }

    private fun bluesRecommendations(
        scale: ScaleMode,
        rootPc: Int
    ): List<ChordRecommendation> {
        val scalePitchClasses = scale.pitchClasses(rootPc)
        val definitions = listOf(
            Triple(rootPc, Chords.DOMINANT_7, "I7"),
            Triple(Pitch.pitchClass(rootPc + 5), Chords.DOMINANT_7, "IV7"),
            Triple(Pitch.pitchClass(rootPc + 7), Chords.DOMINANT_7, "V7"),
            Triple(Pitch.pitchClass(rootPc + 3), Chords.MAJOR, "bIII"),
            Triple(Pitch.pitchClass(rootPc + 10), Chords.MAJOR, "bVII")
        )
        return definitions.map { (chordRoot, quality, label) ->
            ChordRecommendation(
                rootPc = chordRoot,
                quality = quality,
                degreeLabel = label,
                fit = fitCount(chordRoot, quality, scalePitchClasses),
                toneCount = quality.intervals.distinct().size,
                kind = RecommendationKind.BLUES
            )
        }
    }

    private fun fitCount(
        rootPc: Int,
        quality: ChordQuality,
        scalePitchClasses: Set<Int>
    ): Int = quality.intervals
        .map { Pitch.pitchClass(rootPc + it) }
        .distinct()
        .count { it in scalePitchClasses }

    private fun selectedDegreeOrder(
        scale: ScaleMode,
        rootPc: Int,
        chordRootPc: Int
    ): Int {
        val degree = scale.degreeOf(rootPc, chordRootPc)
        return if (degree > 0) degree else Int.MAX_VALUE
    }

    private fun romanFor(degree: Int, quality: ChordQuality): String {
        val base = ROMAN.getOrElse(degree - 1) { "?" }
        val intervals = quality.intervals
            .map { Pitch.pitchClass(it) }
            .toSet()
        val minor = 3 in intervals && 4 !in intervals
        val diminished = 6 in intervals && 7 !in intervals
        val augmented = 8 in intervals && 7 !in intervals
        val roman = if (minor || diminished) base.lowercase() else base
        val suffix = when {
            diminished -> "°"
            augmented -> "+"
            10 in intervals -> "7"
            11 in intervals -> "maj7"
            else -> ""
        }
        return roman + suffix
    }
}
