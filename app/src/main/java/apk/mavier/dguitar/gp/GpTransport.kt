package apk.mavier.dguitar.gp

import apk.mavier.dguitar.presentation.common.Scheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class GpPlaybackStatus { IDLE, PLAYING, PAUSED, FINISHED }

data class GpTransportState(
    val status: GpPlaybackStatus,
    val trackIndex: Int,
    val speed: Float = 1f
)

/** Audio output consumed by the transport; implemented on top of the app's sampler. */
interface GpAudioSink {
    fun pluck(stringIndex: Int, midi: Int)
    fun silence()

    object Silent : GpAudioSink {
        override fun pluck(stringIndex: Int, midi: Int) = Unit
        override fun silence() = Unit
    }
}

/**
 * Drives Guitar Pro playback independently from the UI. It owns the clock,
 * seeks, note triggering and the observable state read by the fretboard view.
 */
class GpTransport(
    val song: GpSong,
    private val sink: GpAudioSink,
    private val scheduler: Scheduler,
    private val clock: () -> Long,
    private val tickIntervalMs: Long = DEFAULT_TICK_MS
) {

    private val _state = MutableStateFlow(
        GpTransportState(
            status = GpPlaybackStatus.IDLE,
            trackIndex = 0,
            speed = 1f
        )
    )
    val state: StateFlow<GpTransportState> = _state.asStateFlow()

    private val _playheadMs = MutableStateFlow(0L)
    val playheadMs: StateFlow<Long> = _playheadMs.asStateFlow()

    private val _activeNoteIds = MutableStateFlow<Set<Long>>(emptySet())
    val activeNoteIds: StateFlow<Set<Long>> = _activeNoteIds.asStateFlow()

    private var anchorPositionMs = 0L
    private var anchorClockMs = 0L
    private var lastPositionMs = 0L
    private var tickTask: Scheduler.Cancellable? = null

    val durationMs: Long
        get() = song.durationMs

    val trackIndex: Int
        get() = _state.value.trackIndex

    val currentTrack: GpTrack?
        get() = song.tracks.getOrNull(trackIndex)

    fun play() {
        val current = _state.value
        if (current.status == GpPlaybackStatus.PLAYING) return
        if (durationMs <= 0L) return
        var position = _playheadMs.value
        if (current.status == GpPlaybackStatus.FINISHED || position >= durationMs) {
            position = 0L
        }
        anchorPositionMs = position
        anchorClockMs = clock()
        lastPositionMs = position
        _state.value = current.copy(status = GpPlaybackStatus.PLAYING)
        publish(position)
        triggerNotes(position, position + 1L)
        scheduleTick()
    }

    fun pause() {
        if (_state.value.status != GpPlaybackStatus.PLAYING) return
        val position = currentPosition()
        cancelTick()
        sink.silence()
        anchorPositionMs = position
        anchorClockMs = clock()
        lastPositionMs = position
        _state.value = _state.value.copy(status = GpPlaybackStatus.PAUSED)
        publish(position)
    }

    fun toggle() {
        if (_state.value.status == GpPlaybackStatus.PLAYING) pause() else play()
    }

    fun stop() {
        val wasPlaying = _state.value.status == GpPlaybackStatus.PLAYING
        cancelTick()
        if (wasPlaying) sink.silence()
        else sink.silence()
        anchorPositionMs = 0L
        anchorClockMs = clock()
        lastPositionMs = 0L
        _state.value = _state.value.copy(status = GpPlaybackStatus.IDLE)
        publish(0L)
    }

    fun seekTo(timeMs: Long) {
        val target = timeMs.coerceIn(0L, durationMs)
        val status = _state.value.status
        val wasPlaying = status == GpPlaybackStatus.PLAYING
        cancelTick()
        if (wasPlaying) sink.silence()
        anchorPositionMs = target
        anchorClockMs = clock()
        lastPositionMs = target
        if (wasPlaying) {
            triggerNotes(target, target + 1L)
            scheduleTick()
        } else {
            val newStatus = when {
                target >= durationMs && durationMs > 0L -> GpPlaybackStatus.FINISHED
                status == GpPlaybackStatus.IDLE && target == 0L -> GpPlaybackStatus.IDLE
                else -> GpPlaybackStatus.PAUSED
            }
            _state.value = _state.value.copy(status = newStatus)
        }
        publish(target)
    }

    fun seekToBar(barIndex: Int) {
        val bar = song.bars.getOrNull(barIndex) ?: return
        seekTo(bar.startMs)
    }

    fun skipToNextBar() {
        val current = positionNow()
        val next = song.bars.firstOrNull { it.startMs > current } ?: return
        seekTo(next.startMs)
    }

    fun skipToPreviousBar() {
        val current = positionNow()
        if (current <= 0L) return
        val bar = song.bars.lastOrNull { it.startMs < current } ?: song.bars.firstOrNull() ?: return
        seekTo(bar.startMs)
    }

    fun selectTrack(index: Int) {
        if (index !in song.tracks.indices) return
        if (index == trackIndex && _state.value.status == GpPlaybackStatus.IDLE) return
        cancelTick()
        sink.silence()
        anchorPositionMs = 0L
        anchorClockMs = clock()
        lastPositionMs = 0L
        _state.value = _state.value.copy(
            status = GpPlaybackStatus.IDLE,
            trackIndex = index
        )
        publish(0L)
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        val status = _state.value.status
        if (status == GpPlaybackStatus.PLAYING) {
            val position = currentPosition()
            cancelTick()
            anchorPositionMs = position
            anchorClockMs = clock()
            lastPositionMs = position
            _state.value = _state.value.copy(speed = clamped)
            scheduleTick()
        } else {
            _state.value = _state.value.copy(speed = clamped)
        }
    }

    /** Current position, taking an in-flight playback interval into account. */
    fun positionNow(): Long = currentPosition()

    /** Stops the clock and drops any queued tick. */
    fun release() {
        cancelTick()
        sink.silence()
        if (_state.value.status == GpPlaybackStatus.PLAYING) {
            _state.value = _state.value.copy(status = GpPlaybackStatus.IDLE)
        }
    }

    private fun scheduleTick() {
        tickTask?.cancel()
        tickTask = scheduler.postDelayed(tickIntervalMs) { onTick() }
    }

    private fun cancelTick() {
        tickTask?.cancel()
        tickTask = null
    }

    private fun onTick() {
        tickTask = null
        if (_state.value.status != GpPlaybackStatus.PLAYING) return
        val target = currentPosition()
        if (target > lastPositionMs) {
            triggerNotes(lastPositionMs + 1L, target + 1L)
            lastPositionMs = target
        }
        publish(target)
        if (target >= durationMs) {
            finish()
        } else {
            scheduleTick()
        }
    }

    private fun finish() {
        cancelTick()
        sink.silence()
        anchorPositionMs = durationMs
        anchorClockMs = clock()
        lastPositionMs = durationMs
        _state.value = _state.value.copy(status = GpPlaybackStatus.FINISHED)
        publish(durationMs)
    }

    private fun currentPosition(): Long {
        val state = _state.value
        if (state.status != GpPlaybackStatus.PLAYING) return anchorPositionMs
        val elapsed = (clock() - anchorClockMs).coerceAtLeast(0L)
        val advanced = (elapsed * state.speed.toDouble()).toLong()
        return (anchorPositionMs + advanced).coerceIn(0L, durationMs)
    }

    private fun triggerNotes(fromInclusive: Long, toExclusive: Long) {
        if (toExclusive <= fromInclusive) return
        val notes = song.notesStartingIn(trackIndex, fromInclusive, toExclusive)
        for (note in notes) {
            sink.pluck(note.stringIndex, note.midi)
        }
    }

    private fun publish(positionMs: Long) {
        _playheadMs.value = positionMs
        val ids = song.activeNotes(trackIndex, positionMs).mapTo(LinkedHashSet()) { it.id }
        val nextIds: Set<Long> = if (ids.isEmpty()) emptySet() else ids
        if (nextIds != _activeNoteIds.value) {
            _activeNoteIds.value = nextIds
        }
    }

    private companion object {
        const val DEFAULT_TICK_MS = 16L
        const val MIN_SPEED = 0.25f
        const val MAX_SPEED = 2f
    }
}
