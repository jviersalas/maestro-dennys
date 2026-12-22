@file:OptIn(ExperimentalUnsignedTypes::class, kotlin.contracts.ExperimentalContracts::class)

package apk.mavier.dguitar.gp

import alphaTab.Settings
import alphaTab.core.ecmaScript.Uint8Array
import alphaTab.core.ecmaScript.Set as AlphaSet
import alphaTab.importer.ScoreLoader
import alphaTab.model.AutomationType
import alphaTab.model.Bar as AlphaBar
import alphaTab.model.Beat as AlphaBeat
import alphaTab.model.Direction
import alphaTab.model.HarmonicType
import alphaTab.model.MasterBar as AlphaMasterBar
import alphaTab.model.Note as AlphaNote
import alphaTab.model.Score as AlphaScore
import alphaTab.model.SlideInType
import alphaTab.model.SlideOutType
import alphaTab.model.Staff as AlphaStaff
import alphaTab.model.Track as AlphaTrack
import alphaTab.model.VibratoType
import kotlin.math.max

class GpParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * The parsed score together with the alphaTab `Score` and the alphaTab track
 * indexes (in the same order as [GpSong.tracks]) needed by the playback module
 * to generate MIDI. `internal`: alphaTab types never escape the module.
 */
internal data class GpParseResult(
    val song: GpSong,
    val score: AlphaScore,
    val projectedTrackIndexes: List<Double>
)

/**
 * Reads Guitar Pro files through alphaTab's importers and projects them onto
 * DGuitar's own model. alphaTab is only used as a parser: no alphaTab type
 * escapes this file.
 */
object GpScoreParser {

    private const val DEFAULT_BPM = 120
    private const val TICKS_PER_QUARTER = 960.0

    @OptIn(ExperimentalUnsignedTypes::class)
    fun parse(bytes: ByteArray): GpSong = parseWithScore(bytes).song

    @OptIn(ExperimentalUnsignedTypes::class)
    internal fun parseWithScore(bytes: ByteArray): GpParseResult {
        if (bytes.isEmpty()) throw GpParseException("El archivo está vacío")
        val score = try {
            ScoreLoader.loadScoreFromBytes(Uint8Array(bytes.asUByteArray()), Settings())
        } catch (error: VirtualMachineError) {
            throw error
        } catch (error: Throwable) {
            throw GpParseException("No se pudo leer el archivo de tablatura", error)
        }
        return try {
            project(score)
        } catch (error: GpParseException) {
            throw error
        } catch (error: VirtualMachineError) {
            throw error
        } catch (error: Throwable) {
            throw GpParseException("El archivo de tablatura está dañado o incompleto", error)
        }
    }

    private fun project(score: AlphaScore): GpParseResult {
        val masterBars = score.masterBars
        if (masterBars.length == 0.0) throw GpParseException("La partitura no tiene compases")

        val occurrences = PlaybackPlanBuilder(masterBars).build()
        if (occurrences.isEmpty()) throw GpParseException("La partitura no tiene compases reproducibles")

        val tempoMap = TempoMap.build(score, masterBars, occurrences)
        val selectedStaves = ArrayList<Pair<AlphaTrack, AlphaStaff>>()
        for (track in score.tracks) {
            if (track.isPercussion) continue
            val staff = track.staves.firstOrNull { it.isStringed && !it.isPercussion } ?: continue
            selectedStaves.add(track to staff)
        }
        if (selectedStaves.isEmpty()) {
            throw GpParseException("El archivo no contiene pistas de cuerda")
        }

        val bars = occurrences.mapIndexed { index, occurrence ->
            val masterBar = masterBars[occurrence.masterBarIndex]
            val section = masterBar.section
            val sectionText = sequenceOf(section?.text.orEmpty(), section?.marker.orEmpty())
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() }
            GpBar(
                index = index,
                number = occurrence.masterBarIndex + 1,
                startMs = tempoMap.millisAt(occurrence.startTick),
                endMs = tempoMap.millisAt(occurrence.startTick + occurrence.durationTicks),
                timeSignatureNumerator = masterBar.timeSignatureNumerator.toInt().coerceAtLeast(1),
                timeSignatureDenominator = masterBar.timeSignatureDenominator.toInt().coerceAtLeast(1),
                section = sectionText
            )
        }

        val tracks = selectedStaves.mapIndexed { projectedIndex, (track, staff) ->
            projectTrack(projectedIndex, track, staff, masterBars, occurrences, tempoMap)
        }

        val durationMs = max(
            bars.lastOrNull()?.endMs ?: 0L,
            tracks.flatMap { it.notes }.maxOfOrNull { it.endMs } ?: 0L
        )

        val song = GpSong(
            title = score.title.trim().ifBlank { "Sin título" },
            artist = score.artist.trim(),
            album = score.album.trim(),
            tempo = score.tempo.takeIf { it.isFinite() && it > 0.0 }?.toInt() ?: DEFAULT_BPM,
            bars = bars,
            tracks = tracks,
            durationMs = durationMs
        )
        return GpParseResult(
            song = song,
            score = score,
            projectedTrackIndexes = selectedStaves.map { it.first.index }
        )
    }

    private fun projectTrack(
        projectedIndex: Int,
        track: AlphaTrack,
        staff: AlphaStaff,
        masterBars: alphaTab.collections.List<AlphaMasterBar>,
        occurrences: List<BarOccurrence>,
        tempoMap: TempoMap
    ): GpTrack {
        val tuning = staff.stringTuning.tunings.let { list ->
            List(list.length.toInt()) { index -> list[index].toInt() }
        }
        val capo = staff.capo.toInt()
        val builders = ArrayList<NoteBuilder>()
        val tieOrigins = HashMap<Double, NoteBuilder>()
        var nextId = projectedIndex.toLong() * 1_000_000L

        for (occurrence in occurrences) {
            val barIndex = occurrence.masterBarIndex
            if (barIndex >= staff.bars.length.toInt()) continue
            val bar = staff.bars[barIndex]
            for (voice in bar.voices) {
                for (beat in voice.beats) {
                    if (beat.isEmpty || beat.isRest || beat.notes.length == 0.0) continue
                    val beatStartTick = occurrence.startTick + beat.playbackStart
                    val beatDurationTicks = beat.playbackDuration.takeIf { it > 0.0 }
                        ?: fallbackDurationTicks(beat)
                    val startMs = tempoMap.millisAt(max(0.0, beatStartTick))
                    var endMs = tempoMap.millisAt(max(0.0, beatStartTick + beatDurationTicks))
                    if (endMs <= startMs) endMs = startMs + 1L
                    for (note in beat.notes) {
                        val stringNumber = note.string.toInt()
                        if (stringNumber < 1) continue
                        val stringIndex = tuning.size - stringNumber
                        if (stringIndex !in tuning.indices) continue
                        val fret = note.fret.toInt().coerceAtLeast(0)
                        val midi = tuning[stringIndex] + capo + fret
                        val techniques = techniquesOf(note, beat)
                        val primary = GpTechnique.entries.first { it in techniques }

                        if (note.isTieDestination) {
                            val origin = note.tieOrigin?.let { tieOrigins[it.id] }
                            if (origin != null) {
                                if (endMs > origin.endMs) origin.endMs = endMs
                                tieOrigins[note.id] = origin
                                continue
                            }
                        }

                        val builder = NoteBuilder(
                            id = nextId++,
                            trackIndex = projectedIndex,
                            barIndex = occurrence.playbackBarIndex,
                            beatIndex = beat.index.toInt(),
                            stringIndex = stringIndex,
                            fret = fret,
                            midi = midi,
                            startMs = startMs,
                            endMs = endMs,
                            techniques = techniques,
                            technique = primary
                        )
                        builders.add(builder)
                        tieOrigins[note.id] = builder
                    }
                }
            }
        }

        val notes = builders
            .sortedWith(compareBy<NoteBuilder> { it.startMs }.thenBy { it.stringIndex }.thenBy { it.fret })
            .map { it.build() }
        val maxFret = notes.maxOfOrNull { it.fret } ?: 0

        return GpTrack(
            index = projectedIndex,
            name = track.name.trim().ifBlank { "Pista ${projectedIndex + 1}" },
            tuning = tuning,
            tuningName = staff.stringTuning.name.trim().ifBlank { "Personalizada" },
            capo = capo,
            notes = notes,
            maxFret = maxFret
        )
    }

    private fun fallbackDurationTicks(beat: AlphaBeat): Double = when (beat.duration.value) {
        -4 -> TICKS_PER_QUARTER * 16
        -2 -> TICKS_PER_QUARTER * 8
        1 -> TICKS_PER_QUARTER * 4
        2 -> TICKS_PER_QUARTER * 2
        4 -> TICKS_PER_QUARTER
        8 -> TICKS_PER_QUARTER / 2
        16 -> TICKS_PER_QUARTER / 4
        32 -> TICKS_PER_QUARTER / 8
        64 -> TICKS_PER_QUARTER / 16
        128 -> TICKS_PER_QUARTER / 32
        256 -> TICKS_PER_QUARTER / 64
        else -> TICKS_PER_QUARTER
    }

    private fun techniquesOf(note: AlphaNote, beat: AlphaBeat): Set<GpTechnique> {
        val result = LinkedHashSet<GpTechnique>()
        if (note.isDead) result.add(GpTechnique.MUTED)
        if (note.harmonicType != HarmonicType.None) result.add(GpTechnique.HARMONIC)
        if (note.bendType != alphaTab.model.BendType.None || note.isContinuedBend) {
            result.add(GpTechnique.BEND)
        }
        if (note.slideInType != SlideInType.None ||
            note.slideOutType != SlideOutType.None ||
            note.slideOrigin != null ||
            note.slideTarget != null
        ) {
            result.add(GpTechnique.SLIDE)
        }
        if (note.isLeftHandTapped || beat.tap || beat.slap) result.add(GpTechnique.TAP)
        if (note.isHammerPullOrigin || note.isHammerPullDestination || note.hammerPullOrigin != null) {
            val origin = note.hammerPullOrigin
            val destination = note.hammerPullDestination
            val fromFret = origin?.fret ?: note.fret
            val toFret = destination?.fret ?: note.fret
            if (note.isHammerPullDestination) {
                val source = origin?.fret ?: note.fret
                if (note.fret >= source) result.add(GpTechnique.HAMMER_ON) else result.add(GpTechnique.PULL_OFF)
            } else if (toFret >= fromFret) {
                result.add(GpTechnique.HAMMER_ON)
            } else {
                result.add(GpTechnique.PULL_OFF)
            }
        }
        if (note.vibrato != VibratoType.None || beat.vibrato != VibratoType.None) {
            result.add(GpTechnique.VIBRATO)
        }
        if (note.isPalmMute) result.add(GpTechnique.PALM_MUTE)
        if (result.isEmpty()) result.add(GpTechnique.NORMAL)
        return result
    }

    private class NoteBuilder(
        val id: Long,
        val trackIndex: Int,
        val barIndex: Int,
        val beatIndex: Int,
        val stringIndex: Int,
        val fret: Int,
        val midi: Int,
        val startMs: Long,
        var endMs: Long,
        val techniques: Set<GpTechnique>,
        val technique: GpTechnique
    ) {
        fun build(): GpNote = GpNote(
            id = id,
            trackIndex = trackIndex,
            barIndex = barIndex,
            beatIndex = beatIndex,
            stringIndex = stringIndex,
            fret = fret,
            midi = midi,
            startMs = startMs,
            endMs = endMs,
            techniques = techniques,
            technique = technique
        )
    }
}

private data class BarOccurrence(
    val masterBarIndex: Int,
    val startTick: Double,
    val durationTicks: Double,
    val playbackBarIndex: Int
)

/**
 * Expands the score's master bars into playback order, following repeat
 * barlines, alternate endings and D.C./D.S./Coda/Fine directions the same way
 * alphaTab's MIDI generator walks the score.
 */
private class PlaybackPlanBuilder(private val masterBars: alphaTab.collections.List<AlphaMasterBar>) {

    private class RepeatGroupInfo(val opening: Int) {
        val closings = ArrayList<Int>()
        var isClosed = false
    }

    private class RepeatState(val group: RepeatGroupInfo) {
        val iterations = IntArray(group.closings.size)
        var closingIndex = 0
    }

    private enum class PlayState { Normal, Jumped, JumpedAlCoda, JumpedAlDoubleCoda, JumpedAlFine }

    private val groups = HashMap<Int, RepeatGroupInfo>()
    private val repeatStack = ArrayList<RepeatState>()
    private val groupsOnStack = HashSet<RepeatGroupInfo>()
    private var previousAlternateEndings = 0
    private var state = PlayState.Normal
    private var index = 0
    private val barCount = masterBars.length.toInt()

    fun build(): List<BarOccurrence> {
        buildGroups()
        val result = ArrayList<BarOccurrence>()
        var playheadTick = 0.0
        var guard = 0
        while (index < barCount && guard++ < MAX_STEPS) {
            val masterBar = masterBars[index.toDouble().toInt()]
            val duration = masterBar.calculateDuration().coerceAtLeast(0.0)
            val shouldPlay = processCurrent(masterBar)
            if (shouldPlay) {
                result.add(
                    BarOccurrence(
                        masterBarIndex = index,
                        startTick = playheadTick,
                        durationTicks = duration,
                        playbackBarIndex = result.size
                    )
                )
                playheadTick += duration
            }
            if (!moveNextWithDirections()) {
                moveNextWithNormalRepeats()
            }
        }
        return result
    }

    private fun buildGroups() {
        val opened = ArrayList<RepeatGroupInfo>()
        var current: RepeatGroupInfo? = null
        var properlyOpened = 0
        for (barIndex in 0 until barCount) {
            val masterBar = masterBars[barIndex]
            if (masterBar.isRepeatStart) {
                if (current?.isClosed == true && opened.isNotEmpty()) {
                    opened.removeAt(opened.lastIndex)
                    properlyOpened--
                }
                current = RepeatGroupInfo(barIndex).also {
                    opened.add(it)
                    properlyOpened++
                }
            } else if (current == null) {
                current = RepeatGroupInfo(barIndex).also { opened.add(it) }
            }
            val group = current!!
            groups[barIndex] = group
            if (masterBar.repeatCount > 0.0) {
                group.closings.add(barIndex)
                group.isClosed = true
                if (properlyOpened > 1 && opened.isNotEmpty()) {
                    opened.removeAt(opened.lastIndex)
                    properlyOpened--
                    current = opened.lastOrNull()
                }
            }
        }
    }

    private fun processCurrent(masterBar: AlphaMasterBar): Boolean {
        var shouldPlay = true
        if (state == PlayState.Normal) {
            var alternateEndings = masterBar.alternateEndings.toInt()
            if (alternateEndings == 0) alternateEndings = previousAlternateEndings
            val group = groups[index]
            if (group != null && group.isClosed && group.opening == index) {
                if (!groupsOnStack.contains(group)) {
                    repeatStack.add(RepeatState(group))
                    groupsOnStack.add(group)
                    previousAlternateEndings = 0
                    alternateEndings = masterBar.alternateEndings.toInt()
                }
            }
            if (repeatStack.isEmpty() || alternateEndings == 0) {
                shouldPlay = true
            } else {
                val repeat = repeatStack.last()
                val iteration = if (repeat.iterations.isEmpty()) 0
                else repeat.iterations[repeat.closingIndex.coerceIn(0, repeat.iterations.lastIndex)]
                previousAlternateEndings = alternateEndings
                shouldPlay = (alternateEndings and (1 shl iteration)) != 0
            }
        }
        return shouldPlay
    }

    private fun resetRepeats() {
        repeatStack.clear()
        groupsOnStack.clear()
        previousAlternateEndings = 0
    }

    private fun hasDirection(direction: Direction): Boolean {
        val directions: AlphaSet<Direction>? = masterBars[index].directions
        return directions != null && directions.has(direction)
    }

    private fun moveNextWithDirections(): Boolean {
        val hasDirections = masterBars[index].directions != null && masterBars[index].directions!!.size > 0
        if (state == PlayState.Normal && !hasDirections) return false
        if (!hasDirections) {
            index++
            return true
        }
        when (state) {
            PlayState.Normal -> {
                if (handleDaCapo(Direction.JumpDaCapo, PlayState.Jumped) ||
                    handleDaCapo(Direction.JumpDaCapoAlCoda, PlayState.JumpedAlCoda) ||
                    handleDaCapo(Direction.JumpDaCapoAlDoubleCoda, PlayState.JumpedAlDoubleCoda) ||
                    handleDaCapo(Direction.JumpDaCapoAlFine, PlayState.JumpedAlFine)
                ) return true
                if (handleDalSegno(Direction.JumpDalSegno, PlayState.Jumped, Direction.TargetSegno) ||
                    handleDalSegno(Direction.JumpDalSegnoAlCoda, PlayState.JumpedAlCoda, Direction.TargetSegno) ||
                    handleDalSegno(Direction.JumpDalSegnoAlDoubleCoda, PlayState.JumpedAlDoubleCoda, Direction.TargetSegno) ||
                    handleDalSegno(Direction.JumpDalSegnoAlFine, PlayState.JumpedAlFine, Direction.TargetSegno)
                ) return true
                if (handleDalSegno(Direction.JumpDalSegnoSegno, PlayState.Jumped, Direction.TargetSegnoSegno) ||
                    handleDalSegno(Direction.JumpDalSegnoSegnoAlCoda, PlayState.JumpedAlCoda, Direction.TargetSegnoSegno) ||
                    handleDalSegno(Direction.JumpDalSegnoSegnoAlDoubleCoda, PlayState.JumpedAlDoubleCoda, Direction.TargetSegnoSegno) ||
                    handleDalSegno(Direction.JumpDalSegnoSegnoAlFine, PlayState.JumpedAlFine, Direction.TargetSegnoSegno)
                ) return true
                return false
            }
            PlayState.Jumped -> {
                index++
                return true
            }
            PlayState.JumpedAlCoda -> {
                if (handleDaCoda(Direction.JumpDaCoda, Direction.TargetCoda)) return true
                index++
                return true
            }
            PlayState.JumpedAlDoubleCoda -> {
                if (handleDaCoda(Direction.JumpDaDoubleCoda, Direction.TargetDoubleCoda)) return true
                index++
                return true
            }
            PlayState.JumpedAlFine -> {
                if (hasDirection(Direction.TargetFine)) {
                    index = barCount
                    return true
                }
                index++
                return true
            }
        }
    }

    private fun handleDaCapo(daCapo: Direction, newState: PlayState): Boolean {
        if (!hasDirection(daCapo)) return false
        index = 0
        state = newState
        resetRepeats()
        return true
    }

    private fun handleDalSegno(dalSegno: Direction, newState: PlayState, target: Direction): Boolean {
        if (!hasDirection(dalSegno)) return false
        val segno = findJumpTarget(target, index, backwardsFirst = true)
        if (segno < 0) return false
        index = segno
        state = newState
        resetRepeats()
        return true
    }

    private fun handleDaCoda(daCoda: Direction, target: Direction): Boolean {
        if (!hasDirection(daCoda)) return false
        val coda = findJumpTarget(target, index, backwardsFirst = false)
        if (coda < 0) {
            index++
            return true
        }
        index = coda
        state = PlayState.Normal
        return true
    }

    private fun findJumpTarget(toFind: Direction, fromIndex: Int, backwardsFirst: Boolean): Int {
        val forward = { findForward(toFind, fromIndex) }
        val backward = { findBackward(toFind, fromIndex) }
        return if (backwardsFirst) {
            backward().takeIf { it >= 0 } ?: forward()
        } else {
            forward().takeIf { it >= 0 } ?: backward()
        }
    }

    private fun findForward(toFind: Direction, fromIndex: Int): Int {
        var cursor = fromIndex
        while (cursor < barCount) {
            val directions = masterBars[cursor].directions
            if (directions != null && directions.has(toFind)) return cursor
            cursor++
        }
        return -1
    }

    private fun findBackward(toFind: Direction, fromIndex: Int): Int {
        var cursor = fromIndex
        while (cursor >= 0) {
            val directions = masterBars[cursor].directions
            if (directions != null && directions.has(toFind)) return cursor
            cursor--
        }
        return -1
    }

    private fun moveNextWithNormalRepeats() {
        val masterBar = masterBars[index]
        val repeatCount = masterBar.repeatCount.toInt() - 1
        if (repeatStack.isNotEmpty() && repeatCount > 0) {
            val repeat = repeatStack.last()
            if (repeat.iterations.isEmpty()) {
                index++
                return
            }
            val closingIndex = repeat.closingIndex.coerceIn(0, repeat.iterations.lastIndex)
            repeat.closingIndex = closingIndex
            val iteration = repeat.iterations[closingIndex]
            if (iteration < repeatCount) {
                index = repeat.group.opening
                repeat.iterations[repeat.closingIndex]++
                for (i in 0 until repeat.closingIndex) repeat.iterations[i] = 0
                repeat.closingIndex = 0
                previousAlternateEndings = 0
            } else if (repeat.closingIndex < repeat.group.closings.size - 1) {
                repeat.closingIndex++
                index++
            } else {
                repeatStack.removeAt(repeatStack.lastIndex)
                groupsOnStack.remove(repeat.group)
                index++
            }
        } else {
            index++
        }
    }

    private companion object {
        const val MAX_STEPS = 100_000
    }
}

private data class TempoPoint(val tick: Double, val tempo: Double, val startMs: Long)

/** Piecewise-constant tempo map over the expanded playback timeline (in quarter ticks). */
private class TempoMap(private val points: List<TempoPoint>) {

    fun millisAt(tick: Double): Long {
        if (points.isEmpty()) return 0L
        var low = 0
        var high = points.size - 1
        var found = 0
        while (low <= high) {
            val middle = (low + high) ushr 1
            if (points[middle].tick <= tick) {
                found = middle
                low = middle + 1
            } else {
                high = middle - 1
            }
        }
        val point = points[found]
        val msPerTick = 60_000.0 / (point.tempo * QUARTER_TICKS)
        return point.startMs + ((tick - point.tick) * msPerTick).toLong()
    }

    companion object {
        private const val QUARTER_TICKS = 960.0

        fun build(
            score: AlphaScore,
            masterBars: alphaTab.collections.List<AlphaMasterBar>,
            occurrences: List<BarOccurrence>
        ): TempoMap {
            val raw = ArrayList<Pair<Double, Double>>()
            val initialTempo = score.tempo.takeIf { it.isFinite() && it > 0.0 } ?: 120.0
            raw.add(0.0 to initialTempo)
            for (occurrence in occurrences) {
                val masterBar = masterBars[occurrence.masterBarIndex]
                val automations = masterBar.tempoAutomations
                    .filter { it.type == AutomationType.Tempo && it.value.isFinite() && it.value > 0.0 }
                    .sortedBy { it.ratioPosition }
                for (automation in automations) {
                    val ratio = automation.ratioPosition.coerceIn(0.0, 1.0)
                    val tick = occurrence.startTick + occurrence.durationTicks * ratio
                    raw.add(tick to automation.value)
                }
            }
            raw.sortBy { it.first }
            val merged = ArrayList<Pair<Double, Double>>(raw.size)
            for (entry in raw) {
                if (merged.isNotEmpty() && merged.last().first == entry.first) {
                    merged[merged.lastIndex] = entry
                } else {
                    merged.add(entry)
                }
            }
            if (merged.isEmpty() || merged[0].first > 0.0) {
                merged.add(0, 0.0 to initialTempo)
            }
            val points = ArrayList<TempoPoint>(merged.size)
            var elapsedMs = 0L
            for (index in merged.indices) {
                val (tick, tempo) = merged[index]
                if (index > 0) {
                    val previous = points[index - 1]
                    val msPerTick = 60_000.0 / (previous.tempo * QUARTER_TICKS)
                    elapsedMs = previous.startMs + ((tick - previous.tick) * msPerTick).toLong()
                }
                points.add(TempoPoint(tick, tempo, elapsedMs))
            }
            return TempoMap(points)
        }
    }
}
