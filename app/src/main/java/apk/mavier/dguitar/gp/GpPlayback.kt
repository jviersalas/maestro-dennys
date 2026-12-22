@file:OptIn(ExperimentalUnsignedTypes::class, kotlin.contracts.ExperimentalContracts::class)

package apk.mavier.dguitar.gp

import alphaTab.core.ecmaScript.Uint8Array
import alphaTab.synth.AlphaSynth
import alphaTab.synth.PlayerState
import alphaTab.synth.PositionChangedEventArgs
import apk.mavier.dguitar.domain.model.SoundKind
import apk.mavier.dguitar.domain.model.SoundProfile
import apk.mavier.dguitar.domain.repository.SoundFontRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.max

enum class GpPlaybackPhase { IDLE, LOADING, READY, ERROR }

data class GpPlaybackError(val message: String)

data class GpPlaybackState(
    val phase: GpPlaybackPhase = GpPlaybackPhase.IDLE,
    val song: GpSong? = null,
    val status: GpPlaybackStatus = GpPlaybackStatus.IDLE,
    val trackIndex: Int = 0,
    val speed: Float = 1f,
    val masterVolume: Int = 100,
    val muted: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val activeNoteIds: Set<Long> = emptySet(),
    val instruments: Map<Int, GpInstrument> = emptyMap(),
    val catalog: List<GpInstrument> = emptyList(),
    val error: GpPlaybackError? = null
) {
    val isPlaying: Boolean
        get() = status == GpPlaybackStatus.PLAYING
}

sealed interface GpPlaybackEvent {
    data class Error(val message: String) : GpPlaybackEvent
}

sealed interface GpIntent {
    data class Open(val bytes: ByteArray) : GpIntent
    object TogglePlay : GpIntent
    object Pause : GpIntent
    data class SeekTo(val positionMs: Long) : GpIntent
    data class SeekToBar(val barIndex: Int) : GpIntent
    object NextBar : GpIntent
    object PreviousBar : GpIntent
    data class SelectTrack(val index: Int) : GpIntent
    data class SetSpeed(val speed: Float) : GpIntent
    data class SelectInstrument(val trackIndex: Int, val instrument: GpInstrument) : GpIntent
    data class SetMasterVolume(val volume: Int) : GpIntent
    object ToggleMute : GpIntent
    data class AuditionNote(val note: GpNote) : GpIntent
    data class AuditionFret(val stringIndex: Int, val fret: Int) : GpIntent
    object RefreshInstruments : GpIntent
    object OnBackground : GpIntent
    object OnForeground : GpIntent
}

/**
 * Playback façade for the Guitar Pro reader: parses `.gp` through alphaTab,
 * synthesizes audio with alphaSynth + SoundFont (so bends/vibrato/slides sound),
 * and drives the reader's clock. All alphaTab types are confined here.
 *
 * All work runs on a dedicated thread; [dispatch] is thread-safe and intents are
 * processed in order. [close] is idempotent.
 */
class GpPlayback private constructor(
    private val soundFontRepository: SoundFontRepository
) : AutoCloseable {

    private val playerExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "GpPlayback").apply { priority = Thread.NORM_PRIORITY }
    }
    private val resumeScheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "GpPlaybackResume").apply { priority = Thread.NORM_PRIORITY }
    }

    private val stateLock = Any()
    private val _state = MutableStateFlow(GpPlaybackState())
    val state: StateFlow<GpPlaybackState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<GpPlaybackEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<GpPlaybackEvent> = _events.asSharedFlow()

    // Engine state — only touched on the player thread.
    private var synth: AlphaSynth? = null
    private var parsed: GpParseResult? = null
    private var trackInstruments: List<GpInstrument> = emptyList()
    private var patchedFonts: List<GpPatchedFont> = emptyList()
    private var catalog: List<GpInstrument> = emptyList()
    private var loadedFontKeys: MutableSet<String> = HashSet()
    private var pendingPlay = false
    private var auditionResume = false
    @Volatile private var closed = false

    private val positionListener: (PositionChangedEventArgs) -> Unit = { args ->
        val synth = this.synth
        if (synth != null) {
            val speed = synth.playbackSpeed
            val posMs = (args.currentTime * speed).toLong().coerceAtLeast(0L)
            val durMs = (args.endTime * speed).toLong().coerceAtLeast(0L)
            val song = parsed?.song
            val trackIndex = currentTrackIndex()
            val ids = song?.activeNotes(trackIndex, posMs).orEmpty().mapTo(LinkedHashSet()) { it.id }
            updateState { it.copy(positionMs = posMs, durationMs = durMs, activeNoteIds = ids) }
        }
    }

    private val finishedListener: () -> Unit = {
        updateState { s ->
            s.copy(status = GpPlaybackStatus.FINISHED, positionMs = s.durationMs)
        }
    }

    fun dispatch(intent: GpIntent) {
        if (closed) return
        playerExecutor.execute { handle(intent) }
    }

    override fun close() {
        if (closed) return
        closed = true
        playerExecutor.execute {
            synth?.destroy()
            synth = null
        }
        playerExecutor.shutdown()
        resumeScheduler.shutdown()
    }

    // ---------------------------------------------------------------------
    // Intent handling (player thread)
    // ---------------------------------------------------------------------

    private fun handle(intent: GpIntent) {
        if (closed) return
        when (intent) {
            is GpIntent.Open -> open(intent.bytes)
            GpIntent.TogglePlay -> togglePlay()
            GpIntent.Pause -> pausePlayback()
            is GpIntent.SeekTo -> seekTo(intent.positionMs)
            is GpIntent.SeekToBar -> seekToBar(intent.barIndex)
            GpIntent.NextBar -> skipBar(next = true)
            GpIntent.PreviousBar -> skipBar(next = false)
            is GpIntent.SelectTrack -> selectTrack(intent.index)
            is GpIntent.SetSpeed -> setSpeed(intent.speed)
            is GpIntent.SelectInstrument -> selectInstrument(intent.trackIndex, intent.instrument)
            is GpIntent.SetMasterVolume -> setMasterVolume(intent.volume)
            GpIntent.ToggleMute -> setMute(!currentState().muted)
            is GpIntent.AuditionNote -> auditionNote(intent.note)
            is GpIntent.AuditionFret -> auditionFret(intent.stringIndex, intent.fret)
            GpIntent.RefreshInstruments -> refreshInstruments()
            GpIntent.OnBackground -> pauseForBackground()
            GpIntent.OnForeground -> onForeground()
        }
    }

    // ---------------------------------------------------------------------
    // Loading
    // ---------------------------------------------------------------------

    private fun open(bytes: ByteArray) {
        updateState { it.copy(phase = GpPlaybackPhase.LOADING, error = null) }
        pendingPlay = false

        val parsed = try {
            GpScoreParser.parseWithScore(bytes)
        } catch (error: GpParseException) {
            fail(GpPlaybackError(error.message ?: "No se pudo leer el archivo"))
            return
        } catch (error: Throwable) {
            fail(GpPlaybackError(error.message ?: "No se pudo leer el archivo"))
            return
        }

        if (!buildCatalog()) {
            fail(GpPlaybackError("No se pudieron cargar los instrumentos"))
            return
        }

        val song = parsed.song
        val defaults = song.tracks.map { track -> defaultInstrument(track.isBass) }
        val instruments = defaults.map { it ?: return fail(GpPlaybackError("No hay instrumentos disponibles")) }

        this.parsed = parsed
        this.trackInstruments = instruments

        val midi = GpMidiBuilder.build(parsed, instruments)

        val synth = ensureSynth()
        synth.stop()
        loadAllFonts(synth)
        applyMasterVolume(synth)
        applyMute(synth)
        applySpeed(synth)
        synth.loadMidiFile(midi)

        val durMs = (synth.loadedMidiInfo?.endTime?.times(synth.playbackSpeed))?.toLong() ?: song.durationMs
        updateState {
            it.copy(
                phase = GpPlaybackPhase.READY,
                song = song,
                status = GpPlaybackStatus.IDLE,
                trackIndex = 0,
                positionMs = 0L,
                durationMs = durMs,
                activeNoteIds = emptySet(),
                instruments = instruments.withIndex().associate { (i, inst) -> i to inst },
                catalog = catalog,
                error = null
            )
        }

        if (pendingPlay) {
            pendingPlay = false
            startPlayback()
        }
    }

    private fun buildCatalog(): Boolean {
        val sources = ArrayList<GpFontSource>()
        for (profile in fontProfiles()) {
            val bytes = soundFontRepository.readBytes(profile) ?: continue
            sources.add(GpFontSource(profileKey(profile), bytes))
        }
        if (sources.isEmpty()) return false
        patchedFonts = GpSf2Catalog.build(sources)
        if (patchedFonts.isEmpty()) return false
        val instruments = ArrayList<GpInstrument>()
        for (font in patchedFonts) {
            val raw = sources.first { it.key == font.key }.bytes
            instruments.addAll(GpSf2Catalog.instrumentsOf(font.key, raw, font.bank))
        }
        catalog = instruments
        return true
    }

    private fun fontProfiles(): List<SoundProfile> = buildList {
        add(SoundProfile(SoundKind.BUNDLED, GUITAR_FONT))
        add(SoundProfile(SoundKind.BUNDLED, BASS_FONT))
        for (name in soundFontRepository.importedNames()) {
            add(SoundProfile.imported(name))
        }
    }

    private fun profileKey(profile: SoundProfile): String = when (profile.kind) {
        SoundKind.BUNDLED -> profile.id
        SoundKind.IMPORTED -> "imported:${profile.id}"
        SoundKind.SYNTHETIC -> "synthetic"
    }

    private fun ensureSynth(): AlphaSynth {
        var synth = this.synth
        if (synth == null) {
            synth = AlphaSynth(GpAudioOutput(), BUFFER_TIME_MS)
            synth.positionChanged.on(positionListener)
            synth.finished.on(finishedListener)
            this.synth = synth
        }
        return synth
    }

    private fun loadAllFonts(synth: AlphaSynth) {
        loadedFontKeys = HashSet()
        var append = false
        for (font in patchedFonts) {
            synth.loadSoundFont(Uint8Array(font.bytes.asUByteArray()), append)
            loadedFontKeys.add(font.key)
            append = true
        }
    }

    private fun ensureFontLoaded(synth: AlphaSynth, fontKey: String) {
        if (fontKey in loadedFontKeys) return
        val font = patchedFonts.firstOrNull { it.key == fontKey } ?: return
        synth.loadSoundFont(Uint8Array(font.bytes.asUByteArray()), true)
        loadedFontKeys.add(fontKey)
    }

    private fun fail(error: GpPlaybackError) {
        updateState { it.copy(phase = GpPlaybackPhase.ERROR, error = error) }
        _events.tryEmit(GpPlaybackEvent.Error(error.message))
    }

    // ---------------------------------------------------------------------
    // Transport
    // ---------------------------------------------------------------------

    private fun togglePlay() {
        val s = currentState()
        if (s.phase != GpPlaybackPhase.READY) {
            pendingPlay = true
            return
        }
        if (s.isPlaying) pausePlayback() else startPlayback()
    }

    private fun startPlayback() {
        val synth = this.synth ?: return
        val s = currentState()
        if (s.status == GpPlaybackStatus.FINISHED || s.positionMs >= s.durationMs) {
            synth.timePosition = 0.0
        }
        auditionResume = false
        synth.play()
        updateState { it.copy(status = GpPlaybackStatus.PLAYING) }
    }

    private fun pausePlayback() {
        val synth = this.synth ?: return
        auditionResume = false
        synth.pause()
        updateState { it.copy(status = GpPlaybackStatus.PAUSED) }
    }

    private fun pauseForBackground() {
        val synth = this.synth ?: return
        auditionResume = false
        if (synth.state == PlayerState.Playing) {
            synth.pause()
        }
        updateState { it.copy(status = GpPlaybackStatus.PAUSED) }
    }

    private fun onForeground() {
        // The AudioTrack is self-contained and does not hold audio focus, so
        // there is nothing to re-acquire; keep the paused state as-is.
    }

    private fun seekTo(positionMs: Long) {
        val synth = this.synth ?: return
        val s = currentState()
        val song = s.song ?: return
        val duration = s.durationMs.takeIf { it > 0L } ?: song.durationMs
        val target = positionMs.coerceIn(0L, duration)
        val wasPlaying = s.isPlaying
        val speed = synth.playbackSpeed
        synth.timePosition = target / speed
        val newStatus = when {
            wasPlaying -> GpPlaybackStatus.PLAYING
            target >= duration && duration > 0L -> GpPlaybackStatus.FINISHED
            s.status == GpPlaybackStatus.IDLE && target == 0L -> GpPlaybackStatus.IDLE
            else -> GpPlaybackStatus.PAUSED
        }
        updateState { it.copy(status = newStatus, positionMs = target) }
    }

    private fun seekToBar(barIndex: Int) {
        val song = currentState().song ?: return
        val bar = song.bars.getOrNull(barIndex) ?: return
        seekTo(bar.startMs)
    }

    private fun skipBar(next: Boolean) {
        val song = currentState().song ?: return
        val current = currentState().positionMs
        val bar: GpBar? = if (next) {
            song.bars.firstOrNull { it.startMs > current }
        } else {
            song.bars.lastOrNull { it.startMs < current }
                ?: song.bars.firstOrNull()
        }
        val target = bar ?: return
        seekTo(target.startMs)
    }

    private fun selectTrack(index: Int) {
        val song = currentState().song ?: return
        if (index !in song.tracks.indices) return
        val position = currentState().positionMs
        val ids = song.activeNotes(index, position).mapTo(LinkedHashSet()) { it.id }
        updateState { it.copy(trackIndex = index, activeNoteIds = ids) }
    }

    private fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        val synth = this.synth
        if (synth != null) synth.playbackSpeed = clamped.toDouble()
        updateState { it.copy(speed = clamped) }
    }

    // ---------------------------------------------------------------------
    // Instrument / mixer
    // ---------------------------------------------------------------------

    private fun setMasterVolume(volume: Int) {
        val clamped = (volume.coerceIn(0, 100) / VOLUME_STEP) * VOLUME_STEP
        val synth = this.synth
        if (synth != null) synth.masterVolume = clamped / 100.0
        updateState { it.copy(masterVolume = clamped) }
    }

    private fun setMute(mute: Boolean) {
        val synth = this.synth
        if (synth != null) {
            for (channel in 0..15) synth.setChannelMute(channel.toDouble(), mute)
        }
        updateState { it.copy(muted = mute) }
    }

    private fun selectInstrument(trackIndex: Int, instrument: GpInstrument) {
        val song = currentState().song ?: return
        if (trackIndex !in song.tracks.indices) return
        val synth = this.synth
        val parsed = this.parsed
        if (synth == null || parsed == null) return

        val wasPlaying = currentState().isPlaying
        val position = currentState().positionMs
        val speed = synth.playbackSpeed

        val updated = trackInstruments.toMutableList()
        updated[trackIndex] = instrument
        trackInstruments = updated

        ensureFontLoaded(synth, instrument.fontKey)

        val midi = GpMidiBuilder.build(parsed, trackInstruments)
        synth.loadMidiFile(midi)

        applyMasterVolume(synth)
        applyMute(synth)
        applySpeed(synth)
        synth.timePosition = position / speed

        val instrumentsMap = trackInstruments.withIndex().associate { (i, inst) -> i to inst }
        updateState { it.copy(instruments = instrumentsMap) }
        if (wasPlaying) synth.play()
    }

    private fun refreshInstruments() {
        val song = currentState().song
        if (song == null) {
            buildCatalog()
            updateState { it.copy(catalog = catalog) }
            return
        }
        val previous = trackInstruments
        if (!buildCatalog()) {
            fail(GpPlaybackError("No se pudieron cargar los instrumentos"))
            return
        }
        val rebuilt = ArrayList<GpInstrument>(song.tracks.size)
        for (track in song.tracks) {
            val prior = previous.getOrNull(track.index)
            val resolved = prior?.let { p ->
                catalog.firstOrNull { it.fontKey == p.fontKey && it.program == p.program }
            } ?: defaultInstrument(track.isBass) ?: continue
            rebuilt.add(resolved)
        }
        if (rebuilt.size != song.tracks.size) {
            fail(GpPlaybackError("No hay instrumentos disponibles"))
            return
        }
        trackInstruments = rebuilt

        val synth = this.synth
        val parsed = this.parsed
        if (synth != null && parsed != null) {
            val wasPlaying = currentState().isPlaying
            val position = currentState().positionMs
            val speed = synth.playbackSpeed
            // Banks may have shifted (import/delete), so reload every font.
            loadAllFonts(synth)
            val midi = GpMidiBuilder.build(parsed, rebuilt)
            synth.loadMidiFile(midi)
            applyMasterVolume(synth)
            applyMute(synth)
            applySpeed(synth)
            synth.timePosition = position / speed
            if (wasPlaying) synth.play()
        }

        updateState {
            it.copy(
                catalog = catalog,
                instruments = rebuilt.withIndex().associate { (i, inst) -> i to inst }
            )
        }
    }

    // ---------------------------------------------------------------------
    // Audition
    // ---------------------------------------------------------------------

    private fun auditionNote(note: GpNote) {
        val song = currentState().song ?: return
        val track = song.tracks.getOrNull(note.trackIndex) ?: return
        val instrument = trackInstruments.getOrNull(note.trackIndex) ?: return
        val lengthTicks = note.durationMs.toTicks(song.tempo)
        audition(track, instrument, note.midi, lengthTicks, note.durationMs)
    }

    private fun auditionFret(stringIndex: Int, fret: Int) {
        val song = currentState().song ?: return
        val track = song.tracks.getOrNull(currentState().trackIndex) ?: return
        val instrument = trackInstruments.getOrNull(track.index) ?: return
        if (stringIndex !in track.tuning.indices) return
        val midi = track.tuning[stringIndex] + track.capo + fret
        val lengthTicks = DEFAULT_AUDITION_MS.toTicks(song.tempo)
        audition(track, instrument, midi, lengthTicks, DEFAULT_AUDITION_MS)
    }

    private fun audition(track: GpTrack, instrument: GpInstrument, midi: Int, lengthTicks: Double, durationMs: Long) {
        val synth = this.synth ?: return
        val channel = melodicChannel(track.index)
        val oneShot = GpMidiBuilder.auditionMidi(channel, instrument.bank, instrument.program, midi, 100, lengthTicks)

        val wasPlaying = currentState().isPlaying
        if (wasPlaying) {
            synth.pause()
        }
        synth.playOneTimeMidiFile(oneShot)

        if (wasPlaying) {
            auditionResume = true
            val delay = max(durationMs + RESUME_TAIL_MS, RESUME_MIN_DELAY_MS)
            resumeScheduler.schedule({
                if (!closed) {
                    try {
                        playerExecutor.execute { resumeAfterAudition() }
                    } catch (_: Exception) {
                    }
                }
            }, delay, TimeUnit.MILLISECONDS)
        }
    }

    private fun resumeAfterAudition() {
        if (closed || !auditionResume) return
        auditionResume = false
        val synth = this.synth ?: return
        val s = currentState()
        if (s.status == GpPlaybackStatus.PAUSED && synth.state == PlayerState.Paused) {
            synth.play()
            updateState { it.copy(status = GpPlaybackStatus.PLAYING) }
        }
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    private fun applyMasterVolume(synth: AlphaSynth) {
        synth.masterVolume = currentState().masterVolume / 100.0
    }

    private fun applyMute(synth: AlphaSynth) {
        val mute = currentState().muted
        for (channel in 0..15) synth.setChannelMute(channel.toDouble(), mute)
    }

    private fun applySpeed(synth: AlphaSynth) {
        synth.playbackSpeed = currentState().speed.toDouble()
    }

    private fun defaultInstrument(isBass: Boolean): GpInstrument? {
        val key = if (isBass) BASS_FONT else GUITAR_FONT
        return catalog.firstOrNull { it.fontKey == key && it.program == 0 }
            ?: catalog.firstOrNull { it.fontKey == key }
            ?: catalog.firstOrNull()
    }

    private fun currentTrackIndex(): Int = currentState().trackIndex

    private fun currentState(): GpPlaybackState = _state.value

    private fun updateState(transform: (GpPlaybackState) -> GpPlaybackState) {
        synchronized(stateLock) {
            _state.value = transform(_state.value)
        }
    }

    private fun Long.toTicks(tempo: Int): Double {
        val ms = this.coerceAtLeast(1L)
        return ms.toDouble() / (60_000.0 / tempo) * TICKS_PER_QUARTER
    }

    companion object {
        private const val GUITAR_FONT = "sf2/guitar_acoustic.sf2"
        private const val BASS_FONT = "sf2/bass_yr.sf2"
        private const val BUFFER_TIME_MS = 300.0
        private const val VOLUME_STEP = 10
        private const val MIN_SPEED = 0.25f
        private const val MAX_SPEED = 2f
        private const val TICKS_PER_QUARTER = 960.0
        private const val DEFAULT_AUDITION_MS = 600L
        private const val RESUME_TAIL_MS = 250L
        private const val RESUME_MIN_DELAY_MS = 450L

        fun create(soundFontRepository: SoundFontRepository): GpPlayback =
            GpPlayback(soundFontRepository)
    }
}
