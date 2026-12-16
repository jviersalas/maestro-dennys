package apk.mavier.dguitar.domain.model

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Extracts the three-note triad inside a wider chord voicing.
 *
 * A four-string voicing of a triad doubles one note, and an extended chord can
 * add sevenths or ninths on top of the triad. The outline layer only wants the
 * triad part, so this module picks one note per triad tone (root, third/sus and
 * fifth) and chooses the tightest combination when a tone is doubled.
 */
object TriadGroups {

    fun triadPositions(
        frets: Map<Int, Int>,
        tuning: Tuning,
        rootPc: Int,
        quality: ChordQuality
    ): Map<Int, Int>? {
        if (frets.size < 3) return null
        val triadPitchClasses = quality.intervals
            .take(3)
            .map { interval -> Pitch.pitchClass(rootPc + interval) }
            .distinct()
        if (triadPitchClasses.size < 3) return null

        val entries = frets.entries.sortedBy { it.key }
        val candidates = triadPitchClasses.map { pitchClass ->
            entries.filter { entry ->
                val openMidi = tuning.strings.getOrNull(entry.key)?.openMidi
                    ?: return@filter false
                Pitch.pitchClass(openMidi + entry.value) == pitchClass
            }
        }
        if (candidates.any { it.isEmpty() }) return null

        var best: Map<Int, Int>? = null
        var bestPerimeter = Float.MAX_VALUE
        fun search(index: Int, chosen: List<Map.Entry<Int, Int>>) {
            if (index == candidates.size) {
                val perimeter = perimeter(chosen)
                if (perimeter < bestPerimeter) {
                    bestPerimeter = perimeter
                    best = chosen.associate { it.key to it.value }
                }
                return
            }
            for (candidate in candidates[index]) {
                search(index + 1, chosen + candidate)
            }
        }
        search(0, emptyList())
        return best
    }

    private fun perimeter(entries: List<Map.Entry<Int, Int>>): Float {
        var total = 0f
        for (i in entries.indices) {
            for (j in i + 1 until entries.size) {
                val a = entries[i]
                val b = entries[j]
                val fretDelta = (a.value - b.value).toFloat()
                val stringDelta = (a.key - b.key).toFloat()
                total += hypot(fretDelta.toDouble(), stringDelta.toDouble()).toFloat()
            }
        }
        return total
    }
}
