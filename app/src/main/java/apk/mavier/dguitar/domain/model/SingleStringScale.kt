package apk.mavier.dguitar.domain.model

/**
 * One scale degree placed on a single string.
 *
 * [cellIndex] is the semitone offset from the lowest root on that string
 * (0..12). It is also the cell the view draws the degree in.
 */
data class SingleStringDegreePosition(
    val cellIndex: Int,
    val fret: Int,
    val degree: Int,
    val label: String,
    val isRoot: Boolean
)

/**
 * Builds the one-octave, single-string view of a scale: from the lowest root
 * on the chosen string up to the root one octave above.
 */
object SingleStringScale {

    const val OCTAVE_FRETS = 12
    const val CELL_COUNT = OCTAVE_FRETS + 1
    const val ROOT_LABEL = "R"

    fun rootFret(rootPc: Int, openMidi: Int): Int =
        ((rootPc - Pitch.pitchClass(openMidi)) % 12 + 12) % 12

    fun positions(
        rootPc: Int,
        scale: ScaleMode,
        openMidi: Int
    ): List<SingleStringDegreePosition> {
        val startFret = rootFret(rootPc, openMidi)
        val result = ArrayList<SingleStringDegreePosition>(scale.intervals.size + 1)
        scale.intervals.forEachIndexed { index, semitone ->
            val degree = index + 1
            val isRoot = semitone == 0
            result.add(
                SingleStringDegreePosition(
                    cellIndex = semitone,
                    fret = startFret + semitone,
                    degree = degree,
                    label = if (isRoot) ROOT_LABEL else scale.degreeName(degree),
                    isRoot = isRoot
                )
            )
        }
        result.add(
            SingleStringDegreePosition(
                cellIndex = OCTAVE_FRETS,
                fret = startFret + OCTAVE_FRETS,
                degree = 1,
                label = ROOT_LABEL,
                isRoot = true
            )
        )
        return result.sortedBy { it.cellIndex }
    }

    /**
     * Default string for the preview: the A string when the tuning has one,
     * otherwise the lowest string.
     */
    fun defaultStringIndex(tuning: Tuning): Int {
        val strings = tuning.strings
        if (strings.isEmpty()) return 0
        val aString = strings.indexOfFirst { Pitch.pitchClass(it.openMidi) == 9 }
        return if (aString >= 0) aString else strings.lastIndex
    }
}
