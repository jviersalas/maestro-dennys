package apk.mavier.dguitar.presentation.common

import apk.mavier.dguitar.domain.model.DrumPattern
import apk.mavier.dguitar.domain.model.SoundProfile
import apk.mavier.dguitar.domain.repository.SoundFontRepository

/**
 * Loads the bundled drum kit once and schedules a one-bar pattern. The audio
 * engine queues each hit so the groove keeps the audio clock instead of the
 * main thread.
 */
class DrumKit(
    private val soundFonts: SoundFontRepository,
    private val audioSession: AudioSession,
    private val isActive: () -> Boolean
) {

    private var loadRequested = false

    fun load() {
        if (loadRequested) return
        loadRequested = true
        soundFonts.load(SoundProfile.bundledDrums) { font ->
            if (isActive()) audioSession.loadPercussion(font)
        }
    }

    /**
     * Schedules [pattern] from the current beat. [startOffsetMs] skips hits
     * that already happened when playback starts in the middle of a bar.
     * [stepMs] lets the caller match meters whose pulse is not a quarter note
     * (6/8), where the default sixteenth grid would halve the bar.
     */
    fun playBar(
        pattern: DrumPattern,
        bpm: Int,
        startOffsetMs: Long = 0L,
        stepMs: Double? = null
    ) {
        pattern.hits.forEach { hit ->
            val due = stepMs?.let { (hit.step * it).toLong() }
                ?: DrumPattern.offsetMs(hit.step, bpm)
            if (due >= startOffsetMs) {
                audioSession.playPercussion(
                    note = hit.note,
                    velocity = hit.velocity,
                    delayMs = due - startOffsetMs
                )
            }
        }
    }

    fun stop() {
        audioSession.clearPercussion()
    }
}
