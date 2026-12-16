package apk.mavier.dguitar.domain.model

/**
 * Fret bounds of the scale notes played inside a CAGED pattern on one string.
 * Open strings (fret 0) are ignored because they live outside the fret grid.
 */
data class ScalePatternStringBounds(
    val stringIndex: Int,
    val minFret: Int,
    val maxFret: Int
)

object ScalePatternOutline {

    fun bounds(
        tuning: Tuning,
        rootPc: Int,
        scale: ScaleMode,
        occurrence: CagedPatternOccurrence,
        maxFret: Int
    ): List<ScalePatternStringBounds> {
        val start = maxOf(occurrence.startFret, 1)
        val end = minOf(occurrence.endFret, maxFret)
        if (start > end) return emptyList()

        val scalePitchClasses = scale.pitchClasses(rootPc)
        val result = ArrayList<ScalePatternStringBounds>()
        tuning.strings.forEachIndexed { stringIndex, string ->
            var minFret = Int.MAX_VALUE
            var maxFretFound = Int.MIN_VALUE
            for (fret in start..end) {
                val pitchClass = Pitch.pitchClass(string.openMidi + fret)
                if (pitchClass !in scalePitchClasses) continue
                if (fret < minFret) minFret = fret
                if (fret > maxFretFound) maxFretFound = fret
            }
            if (minFret <= maxFretFound) {
                result.add(ScalePatternStringBounds(stringIndex, minFret, maxFretFound))
            }
        }
        return result
    }
}
