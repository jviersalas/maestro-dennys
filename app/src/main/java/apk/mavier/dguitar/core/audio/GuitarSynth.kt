package apk.mavier.dguitar.core.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.pow
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random

class GuitarSynth : AudioOutput {

    @Volatile
    override var bassMode: Boolean = false

    @Volatile
    private var soundFont: Sf2SoundFont? = null

    @Volatile
    private var soundFontBank: Int = 0

    @Volatile
    private var soundFontProgram: Int = 0

    @Volatile
    private var percussionFont: Sf2SoundFont? = null

    private companion object {
        const val SAMPLE_RATE = 44100
        const val MAX_VOICES = 24
        const val DRUM_MAX_VOICES = 16
        const val CHUNK = 512
        const val MASTER_GAIN = 0.22f
        const val BASS_MASTER_GAIN = 0.15f
        const val BASS_LOWPASS_ALPHA = 0.10f
        const val DRUM_GAIN = 0.65f
        const val SF2_VELOCITY = 100
    }

    private var track: AudioTrack? = null
    private var thread: Thread? = null

    @Volatile
    private var running = false

    private val voices = ArrayList<PlayableVoice>()
    private val percussionVoices = ArrayList<PlayableVoice>()
    private val voicesLock = Any()
    private val percussionLock = Any()
    private val pendingPercussion = ArrayList<PendingPercussion>()

    @Synchronized
    override fun start() {
        if (running) return

        val minBuffer = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) return

        val bufferSize = max(minBuffer * 2, CHUNK * 2 * 4)
        val audioTrack = createTrack(bufferSize) ?: return

        track = audioTrack
        audioTrack.play()
        running = true
        thread = Thread({ renderLoop() }, "DGuitarSynth").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    private fun createTrack(bufferSize: Int): AudioTrack? {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        return try {
            AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
        } catch (_: Exception) {
            try {
                AudioTrack.Builder()
                    .setAudioAttributes(attributes)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufferSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            } catch (_: Exception) {
                null
            }
        }
    }

    @Synchronized
    override fun stop() {
        running = false
        val worker = thread
        thread = null
        try {
            worker?.join(500)
        } catch (_: InterruptedException) {
        }
        synchronized(voicesLock) { voices.clear() }
        clearPercussion()
        try {
            track?.pause()
            track?.flush()
            track?.release()
        } catch (_: Exception) {
        }
        track = null
    }

    override fun pluck(stringIndex: Int, midi: Int) {
        pluck(stringIndex, midi, bassMode)
    }

    /** Plays a note with an explicit guitar/bass timbre, used by multi-track playback. */
    fun pluck(stringIndex: Int, midi: Int, bass: Boolean) {
        if (!running) return
        val isBass = bass
        val font = soundFont
        if (font != null) {
            val zones = font.zonesFor(
                midi,
                SF2_VELOCITY,
                soundFontBank,
                soundFontProgram
            )
            if (zones.isNotEmpty()) {
                val newVoices = zones.map { zone ->
                    Sf2Voice(zone, midi, SAMPLE_RATE, SF2_VELOCITY)
                }
                synchronized(voicesLock) {
                    for (voice in newVoices) {
                        trimVoices(MAX_VOICES - 1)
                        voices.add(voice)
                    }
                }
                return
            }
        }
        val voice = Voice(frequency(midi), stringIndex, isBass)
        synchronized(voicesLock) {
            trimVoices(MAX_VOICES - 1)
            voices.add(voice)
        }
    }

    fun setSoundFont(font: Sf2SoundFont?, bank: Int = 0, program: Int = 0) {
        soundFont = font
        soundFontBank = bank
        soundFontProgram = program
        synchronized(voicesLock) { voices.clear() }
    }

    /** Stops every currently ringing note without stopping the audio engine. */
    override fun silence() {
        silenceStrings()
        clearPercussion()
    }

    /** Stops the string voices but leaves queued drum strokes untouched. */
    override fun silenceStrings() {
        synchronized(voicesLock) { voices.clear() }
    }

    override fun loadSoundFont(font: Sf2SoundFont?) {
        setSoundFont(font)
    }

    override fun loadPercussionFont(font: Sf2SoundFont?) {
        // Do not clear queued strokes: switching or finishing the load must not
        // cut the groove that is already scheduled for the current bar.
        percussionFont = font
    }

    override fun playPercussion(note: Int, velocity: Int, delayMs: Long) {
        if (!running) return
        val frames = ((delayMs.coerceAtLeast(0L) * SAMPLE_RATE) / 1000L).toInt()
        synchronized(percussionLock) {
            pendingPercussion.add(
                PendingPercussion(
                    framesUntil = frames,
                    note = note,
                    velocity = velocity.coerceIn(0, 127)
                )
            )
        }
    }

    override fun clearPercussion() {
        synchronized(percussionLock) {
            pendingPercussion.clear()
            percussionVoices.clear()
        }
    }

    /** Must be called while holding [voicesLock]. */
    private fun trimVoices(maxSize: Int) {
        while (voices.size > maxSize) {
            val oldest = voices.minByOrNull { it.ageSamples } ?: break
            voices.remove(oldest)
        }
    }

    /** Must be called while holding [percussionLock]. */
    private fun trimPercussionVoices(maxSize: Int) {
        while (percussionVoices.size > maxSize) {
            val oldest = percussionVoices.minByOrNull { it.ageSamples } ?: break
            percussionVoices.remove(oldest)
        }
    }

    /** Must be called while holding [percussionLock]. */
    private fun triggerPendingPercussion() {
        if (pendingPercussion.isEmpty()) return
        val iterator = pendingPercussion.iterator()
        while (iterator.hasNext()) {
            val hit = iterator.next()
            if (hit.framesUntil <= 0) {
                iterator.remove()
                spawnPercussion(hit.note, hit.velocity)
            } else {
                hit.framesUntil--
            }
        }
    }

    /** Must be called while holding [percussionLock]. */
    private fun spawnPercussion(note: Int, velocity: Int) {
        val font = percussionFont
        if (font != null) {
            val zones = font.percussionZones(note, velocity)
            if (zones.isNotEmpty()) {
                zones.forEach { zone ->
                    trimPercussionVoices(DRUM_MAX_VOICES - 1)
                    percussionVoices.add(
                        Sf2Voice(
                            zone = zone,
                            midi = note,
                            outputRate = SAMPLE_RATE,
                            velocity = velocity,
                            transpose = false
                        )
                    )
                }
                return
            }
        }
        trimPercussionVoices(DRUM_MAX_VOICES - 1)
        percussionVoices.add(SyntheticDrumVoice(note, velocity, SAMPLE_RATE))
    }

    private fun frequency(midi: Int): Double = 440.0 * 2.0.pow((midi - 69) / 12.0)

    private fun renderLoop() {
        val audioTrack = track ?: return
        val buffer = ShortArray(CHUNK)
        var bassFilter = 0f

        while (running) {
            val isBass = bassMode
            val hasSoundFont = soundFont != null
            for (i in 0 until CHUNK) {
                var strings = 0f
                synchronized(voicesLock) {
                    var index = 0
                    while (index < voices.size) {
                        val voice = voices[index]
                        strings += voice.next()
                        if (voice.finished) {
                            voices.removeAt(index)
                        } else {
                            index++
                        }
                    }
                }
                if (isBass && !hasSoundFont) {
                    bassFilter += (strings - bassFilter) * BASS_LOWPASS_ALPHA
                    strings = bassFilter
                }
                strings *= if (isBass) BASS_MASTER_GAIN else MASTER_GAIN

                var drums = 0f
                synchronized(percussionLock) {
                    triggerPendingPercussion()
                    var drumIndex = 0
                    while (drumIndex < percussionVoices.size) {
                        val voice = percussionVoices[drumIndex]
                        drums += voice.next()
                        if (voice.finished) {
                            percussionVoices.removeAt(drumIndex)
                        } else {
                            drumIndex++
                        }
                    }
                }

                var mix = strings + drums * DRUM_GAIN
                mix /= (1f + abs(mix))
                buffer[i] = (mix.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            }
            try {
                audioTrack.write(buffer, 0, CHUNK)
            } catch (_: Exception) {
                break
            }
        }
    }

    private class PendingPercussion(
        var framesUntil: Int,
        val note: Int,
        val velocity: Int
    )

    private class Voice(
        frequency: Double,
        stringIndex: Int,
        bass: Boolean
    ) : PlayableVoice {

        private val size: Int = max(2, (SAMPLE_RATE / frequency).toInt())
        private val delayLine = FloatArray(size)
        private var cursor = 0
        private var envelope = 1f
        private val envelopeDecay: Float = if (bass) 0.99996f else 0.99997f
        private val damping: Float = if (bass) {
            when (stringIndex) {
                0 -> 0.9982f
                1 -> 0.9978f
                2 -> 0.9974f
                else -> 0.9970f
            }
        } else {
            when (stringIndex) {
                0 -> 0.9986f
                1 -> 0.9982f
                2 -> 0.9978f
                3 -> 0.9974f
                4 -> 0.9970f
                else -> 0.9966f
            }
        }

        override var ageSamples: Long = 0L
            private set

        override val finished: Boolean
            get() = envelope < 0.0006f || ageSamples > SAMPLE_RATE.toLong() * 6L

        init {
            val brightness = if (bass) {
                (0.18f - stringIndex.coerceIn(0, 5) * 0.025f).coerceAtLeast(0.08f)
            } else {
                (0.34f - stringIndex.coerceIn(0, 5) * 0.03f).coerceAtLeast(0.12f)
            }
            var previous = 0f
            for (i in delayLine.indices) {
                val noise = Random.nextFloat() * 2f - 1f
                previous = previous * (1f - brightness) + noise * brightness
                delayLine[i] = previous
            }
        }

        override fun next(): Float {
            ageSamples++
            val current = delayLine[cursor]
            val following = delayLine[(cursor + 1) % size]
            delayLine[cursor] = (current + following) * 0.5f * damping
            cursor = (cursor + 1) % size
            envelope *= envelopeDecay
            return current * envelope
        }
    }
}
