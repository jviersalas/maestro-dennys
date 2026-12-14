package apk.mavier.dguitar.domain.model

/**
 * A compact chord voicing that uses only the selected strings. String indices
 * follow [Tuning.strings] (0 = highest string).
 *
 * For two-string voicings the finder keeps the root and the chord's
 * characteristic tone (normally the third), which is the "root + third" shell.
 */
data class StringChordVoicing(
    val activeStrings: Set<Int>,
    val frets: Map<Int, Int>,
    val lowestFret: Int,
    val baseFret: Int,
    val fretSpan: Int,
    val barreFret: Int?,
    val isOneFinger: Boolean,
    val distinctNotes: Int,
    val rootInBass: Boolean
) {

    /** Positions ordered from the lowest string to the highest so they can be strummed. */
    val positionsLowToHigh: List<Pair<Int, Int>>
        get() = frets.entries
            .sortedByDescending { it.key }
            .map { it.key to it.value }

    /** True when every string in the voicing is open. */
    val isOpen: Boolean
        get() = frets.values.all { it == 0 }
}

/**
 * Finds voicings that fit in a fret window on a small set of selected strings.
 *
 * This is the whole interface callers need: tuning, chord, selected strings and
 * the maximum fret distance. The search, inversion handling, shell rules and
 * barre detection stay behind this seam.
 */
object SelectedStringChordFinder {

    const val MAX_FRET_DISTANCE = 4
    const val DEFAULT_MAX_FRET = 22

    /** e-B-G, the three thinnest strings. */
    val FIRST_THREE: Set<Int> = setOf(0, 1, 2)

    /** E-A-D, the three lowest strings. */
    val LOW_THREE: Set<Int> = setOf(5, 4, 3)

    /** D-G-B, the string set used by the major shapes in the reference image. */
    val DGB: Set<Int> = setOf(3, 2, 1)

    fun voicings(
        tuning: Tuning,
        rootPc: Int,
        quality: ChordQuality,
        activeStrings: Set<Int>,
        maxFretDistance: Int = MAX_FRET_DISTANCE,
        maxFret: Int = DEFAULT_MAX_FRET
    ): List<StringChordVoicing> {
        if (!isValid(activeStrings, tuning, maxFretDistance, maxFret)) return emptyList()

        val normalizedRoot = Pitch.pitchClass(rootPc)
        val chordPitchClasses = quality.pitchClasses(normalizedRoot)
        val characteristicPc = characteristicPitchClass(normalizedRoot, quality)
        // Use as many different chord tones as the selected strings allow:
        // a 7th chord on four strings should sound its 7th, not only a triad.
        val minimumDistinctNotes = minOf(chordPitchClasses.size, activeStrings.size)
        val strings = activeStrings.sorted()
        val found = LinkedHashMap<Map<Int, Int>, StringChordVoicing>()

        for (windowStart in 0..maxFret) {
            val windowEnd = (windowStart + maxFretDistance).coerceAtMost(maxFret)
            if (windowEnd < windowStart) continue

            val candidates = strings.map { stringIndex ->
                val openMidi = tuning.strings[stringIndex].openMidi
                (windowStart..windowEnd)
                    .filter { fret ->
                        Pitch.pitchClass(openMidi + fret) in chordPitchClasses
                    }
                    .toList()
            }
            if (candidates.any { it.isEmpty() }) continue

            val current = LinkedHashMap<Int, Int>()
            collectCombinations(
                tuning = tuning,
                strings = strings,
                candidates = candidates,
                index = 0,
                current = current,
                normalizedRoot = normalizedRoot,
                characteristicPc = characteristicPc,
                chordPitchClasses = chordPitchClasses,
                minimumDistinctNotes = minimumDistinctNotes,
                maxFretDistance = maxFretDistance,
                maxFret = maxFret,
                found = found
            )
        }

        return found.values.sortedWith(
            compareByDescending<StringChordVoicing> { it.distinctNotes }
                .thenBy { if (it.rootInBass) 0 else 1 }
                .thenBy { it.lowestFret }
                .thenBy { it.fretSpan }
                .thenBy { if (it.isOneFinger) 0 else 1 }
                .thenBy { it.frets.values.sum() }
        )
    }

    private fun characteristicPitchClass(
        normalizedRoot: Int,
        quality: ChordQuality
    ): Int {
        val interval = quality.intervals
            .map { Pitch.pitchClass(it) }
            .firstOrNull { it != 0 }
            ?: 0
        return Pitch.pitchClass(normalizedRoot + interval)
    }

    private fun collectCombinations(
        tuning: Tuning,
        strings: List<Int>,
        candidates: List<List<Int>>,
        index: Int,
        current: LinkedHashMap<Int, Int>,
        normalizedRoot: Int,
        characteristicPc: Int,
        chordPitchClasses: Set<Int>,
        minimumDistinctNotes: Int,
        maxFretDistance: Int,
        maxFret: Int,
        found: MutableMap<Map<Int, Int>, StringChordVoicing>
    ) {
        if (index == strings.size) {
            addIfValid(
                tuning = tuning,
                frets = LinkedHashMap(current),
                activeStrings = strings.toSet(),
                normalizedRoot = normalizedRoot,
                characteristicPc = characteristicPc,
                chordPitchClasses = chordPitchClasses,
                minimumDistinctNotes = minimumDistinctNotes,
                maxFretDistance = maxFretDistance,
                maxFret = maxFret,
                found = found
            )
            return
        }

        val stringIndex = strings[index]
        for (fret in candidates[index]) {
            current[stringIndex] = fret
            collectCombinations(
                tuning = tuning,
                strings = strings,
                candidates = candidates,
                index = index + 1,
                current = current,
                normalizedRoot = normalizedRoot,
                characteristicPc = characteristicPc,
                chordPitchClasses = chordPitchClasses,
                minimumDistinctNotes = minimumDistinctNotes,
                maxFretDistance = maxFretDistance,
                maxFret = maxFret,
                found = found
            )
        }
        current.remove(stringIndex)
    }

    private fun addIfValid(
        tuning: Tuning,
        frets: Map<Int, Int>,
        activeStrings: Set<Int>,
        normalizedRoot: Int,
        characteristicPc: Int,
        chordPitchClasses: Set<Int>,
        minimumDistinctNotes: Int,
        maxFretDistance: Int,
        maxFret: Int,
        found: MutableMap<Map<Int, Int>, StringChordVoicing>
    ) {
        if (frets.size != activeStrings.size) return
        if (frets.any { (_, fret) -> fret < 0 || fret > maxFret }) return

        val lowest = frets.values.minOrNull() ?: return
        val highest = frets.values.maxOrNull() ?: return
        if (highest - lowest > maxFretDistance) return

        val pitchClasses = frets.mapNotNull { (stringIndex, fret) ->
            val string = tuning.strings.getOrNull(stringIndex) ?: return@mapNotNull null
            Pitch.pitchClass(string.openMidi + fret)
        }
        if (pitchClasses.size != frets.size) return
        if (pitchClasses.any { it !in chordPitchClasses }) return
        if (pitchClasses.distinct().size < minimumDistinctNotes) return
        if (normalizedRoot !in pitchClasses) return
        if (characteristicPc !in pitchClasses) return

        val fretted = frets.values.filter { it > 0 }
        val hasOpen = frets.values.any { it == 0 }
        val frettedMin = fretted.minOrNull() ?: 0
        val frettedMax = fretted.maxOrNull() ?: 0
        val baseFret = if (hasOpen || frettedMin <= 1) 1 else frettedMin
        val fretSpan = if (fretted.isEmpty()) {
            4
        } else {
            (frettedMax - baseFret + 1).coerceIn(4, 5)
        }

        // Open strings and voicings whose fretted notes share one fret need at
        // most one finger, but the barre cannot skip an active string. Inactive
        // strings inside the range are not played and do not break the barre.
        val frettedIndices = frets.filterValues { it > 0 }.keys.sorted()
        val activeIndices = frets.keys.sorted()
        val allFrettedNotesShareAFret = fretted.distinct().size <= 1
        val activeStringInsideBarre = if (frettedIndices.size >= 2) {
            val low = frettedIndices.first()
            val high = frettedIndices.last()
            activeIndices.any { index ->
                index in low..high && index !in frettedIndices
            }
        } else {
            false
        }
        val oneFinger = allFrettedNotesShareAFret && !activeStringInsideBarre
        val barre = if (
            frettedIndices.size >= 2 &&
            allFrettedNotesShareAFret &&
            !activeStringInsideBarre
        ) {
            fretted.first()
        } else {
            null
        }
        val distinctNotes = pitchClasses.distinct().size
        val lowestMidi = frets.map { (stringIndex, fret) ->
            tuning.strings[stringIndex].openMidi + fret
        }.minOrNull() ?: 0
        val rootInBass = Pitch.pitchClass(lowestMidi) == normalizedRoot

        found.putIfAbsent(
            frets,
            StringChordVoicing(
                activeStrings = activeStrings,
                frets = frets,
                lowestFret = lowest,
                baseFret = baseFret,
                fretSpan = fretSpan,
                barreFret = barre,
                isOneFinger = oneFinger,
                distinctNotes = distinctNotes,
                rootInBass = rootInBass
            )
        )
    }

    private fun isValid(
        activeStrings: Set<Int>,
        tuning: Tuning,
        maxFretDistance: Int,
        maxFret: Int
    ): Boolean =
        activeStrings.size in 2..tuning.strings.size &&
            activeStrings.all { it in tuning.strings.indices } &&
            maxFretDistance >= 0 &&
            maxFret >= 0
}
