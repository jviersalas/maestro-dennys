package apk.mavier.dguitar.gp

/**
 * Playing techniques that can be attached to a note. The declaration order is
 * also the priority used to pick the primary technique (and therefore the
 * color) when several ones apply to the same note.
 */
enum class GpTechnique(val label: String) {
    MUTED("Apagado"),
    HARMONIC("Armónico"),
    BEND("Bend"),
    SLIDE("Slide"),
    TAP("Tap"),
    HAMMER_ON("Hammer-on"),
    PULL_OFF("Pull-off"),
    VIBRATO("Vibrato"),
    PALM_MUTE("Palm mute"),
    NORMAL("Normal")
}

data class GpNote(
    val id: Long,
    val trackIndex: Int,
    val barIndex: Int,
    val beatIndex: Int,
    /** 0-based string index, 0 is the first (highest) string of the tuning. */
    val stringIndex: Int,
    val fret: Int,
    val midi: Int,
    val startMs: Long,
    val endMs: Long,
    val techniques: Set<GpTechnique>,
    val technique: GpTechnique
) {
    val durationMs: Long
        get() = (endMs - startMs).coerceAtLeast(0L)

    val isOpen: Boolean
        get() = fret == 0
}

data class GpBar(
    val index: Int,
    val number: Int,
    val startMs: Long,
    val endMs: Long,
    val timeSignatureNumerator: Int,
    val timeSignatureDenominator: Int,
    val section: String? = null
)

data class GpTrack(
    val index: Int,
    val name: String,
    /** MIDI note of each open string, ordered from highest to lowest. */
    val tuning: List<Int>,
    val tuningName: String,
    val capo: Int,
    val notes: List<GpNote>,
    val maxFret: Int
) {
    /** Tracks with fewer than six strings are treated as bass for the synth. */
    val isBass: Boolean
        get() = tuning.size < 6
}

data class GpSong(
    val title: String,
    val artist: String,
    val album: String,
    val tempo: Int,
    val bars: List<GpBar>,
    val tracks: List<GpTrack>,
    val durationMs: Long
) {

    private val indexes: List<TrackIndex> by lazy(LazyThreadSafetyMode.NONE) {
        tracks.map { TrackIndex(it.notes) }
    }

    fun activeNotes(trackIndex: Int, timeMs: Long): List<GpNote> =
        indexes.getOrNull(trackIndex)?.activeAt(timeMs).orEmpty()

    fun notesStartingIn(trackIndex: Int, fromMs: Long, toMs: Long): List<GpNote> =
        indexes.getOrNull(trackIndex)?.startingIn(fromMs, toMs).orEmpty()

    /** Notes from every track that start in the inclusive/exclusive interval. */
    fun notesStartingInAll(fromMs: Long, toMs: Long): List<GpNote> {
        if (toMs <= fromMs) return emptyList()
        val result = ArrayList<GpNote>()
        for (trackIndex in indexes.indices) {
            result.addAll(indexes[trackIndex].startingIn(fromMs, toMs))
        }
        result.sortWith(
            compareBy<GpNote> { it.startMs }
                .thenBy { it.trackIndex }
                .thenBy { it.stringIndex }
                .thenBy { it.fret }
        )
        return result
    }

    fun nextOnsetNotes(trackIndex: Int, timeMs: Long): List<GpNote> =
        indexes.getOrNull(trackIndex)?.nextOnset(timeMs).orEmpty()

    fun barIndexAt(timeMs: Long): Int {
        if (bars.isEmpty()) return 0
        val index = bars.binarySearchBy(timeMs) { it.startMs }
        return when {
            index >= 0 -> index
            else -> (-index - 2).coerceAtLeast(0)
        }
    }
}

/** Interval index that answers active/upcoming note queries in O(log n + k). */
private class TrackIndex(notes: List<GpNote>) {

    private val notes: List<GpNote> = notes.sortedBy { it.startMs }
    private val starts = LongArray(this.notes.size) { this.notes[it].startMs }
    private val treeSize: Int
    private val maxEnd: LongArray

    init {
        var size = 1
        while (size < this.notes.size) size = size shl 1
        treeSize = size
        maxEnd = LongArray(size * 2) { MIN_END }
        for (index in this.notes.indices) {
            maxEnd[size + index] = this.notes[index].endMs
        }
        for (node in size - 1 downTo 1) {
            maxEnd[node] = maxOf(maxEnd[node * 2], maxEnd[node * 2 + 1])
        }
    }

    fun activeAt(timeMs: Long): List<GpNote> {
        val limit = upperBound(starts, timeMs)
        if (limit == 0 || notes.isEmpty()) return emptyList()
        val result = ArrayList<GpNote>()
        collect(1, 0, treeSize, limit, timeMs, result)
        return result
    }

    private fun collect(
        node: Int,
        left: Int,
        right: Int,
        limit: Int,
        timeMs: Long,
        out: MutableList<GpNote>
    ) {
        if (left >= limit || maxEnd[node] <= timeMs) return
        if (right - left == 1) {
            if (left < notes.size) out.add(notes[left])
            return
        }
        val middle = (left + right) ushr 1
        collect(node * 2, left, middle, limit, timeMs, out)
        collect(node * 2 + 1, middle, right, limit, timeMs, out)
    }

    fun startingIn(fromMs: Long, toMs: Long): List<GpNote> {
        if (toMs <= fromMs) return emptyList()
        val from = lowerBound(starts, fromMs)
        val to = lowerBound(starts, toMs)
        if (from >= to) return emptyList()
        return notes.subList(from, to)
    }

    fun nextOnset(timeMs: Long): List<GpNote> {
        val first = upperBound(starts, timeMs)
        if (first >= notes.size) return emptyList()
        val start = starts[first]
        var end = first + 1
        while (end < notes.size && starts[end] == start) end++
        return notes.subList(first, end)
    }

    private companion object {
        const val MIN_END = Long.MIN_VALUE

        fun lowerBound(array: LongArray, value: Long): Int {
            var low = 0
            var high = array.size
            while (low < high) {
                val middle = (low + high) ushr 1
                if (array[middle] < value) low = middle + 1 else high = middle
            }
            return low
        }

        fun upperBound(array: LongArray, value: Long): Int {
            var low = 0
            var high = array.size
            while (low < high) {
                val middle = (low + high) ushr 1
                if (array[middle] <= value) low = middle + 1 else high = middle
            }
            return low
        }
    }
}
