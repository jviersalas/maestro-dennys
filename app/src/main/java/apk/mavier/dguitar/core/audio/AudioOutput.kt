package apk.mavier.dguitar.core.audio

/**
 * Small seam in front of the audio engine. Activities depend on this instead
 * of the concrete [GuitarSynth], which keeps lifecycle and sound-profile logic
 * in one module and allows a fake output in tests.
 */
interface AudioOutput {

    var bassMode: Boolean

    fun start()
    fun stop()
    fun pluck(stringIndex: Int, midi: Int)
    fun silence()

    /**
     * Stops ringing instrument notes without touching queued percussion, so a
     * drum groove keeps running while chords are re-attacked.
     */
    fun silenceStrings() {
        silence()
    }

    fun loadSoundFont(font: Sf2SoundFont?)

    /** Loads an optional percussion-only SoundFont (General MIDI bank 128). */
    fun loadPercussionFont(font: Sf2SoundFont?)

    /**
     * Queues a drum stroke. [delayMs] is measured from now and is resolved
     * inside the audio render loop, so sixteenth notes keep a tight spacing.
     */
    fun playPercussion(note: Int, velocity: Int, delayMs: Long)

    /** Drops queued strokes and stops ringing drum voices. */
    fun clearPercussion()
}
