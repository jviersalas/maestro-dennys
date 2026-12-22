@file:OptIn(ExperimentalUnsignedTypes::class, kotlin.contracts.ExperimentalContracts::class)

package apk.mavier.dguitar.gp

import alphaTab.IEventEmitter
import alphaTab.IEventEmitterOfT
import alphaTab.core.ecmaScript.Float32Array
import alphaTab.synth.ISynthOutput
import alphaTab.synth.ISynthOutputDevice
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTimestamp
import android.media.AudioTrack
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

/**
 * Own `ISynthOutput` for alphaSynth, streaming float stereo samples to an
 * `AudioTrack` through a ring buffer and a dedicated writer thread. It mirrors
 * alphaTab's internal `AndroidSynthOutput`/`AndroidAudioWorker` without relying
 * on the `internal` classes (CircularSampleBuffer, EventEmitter, …).
 */
internal class GpAudioOutput : ISynthOutput {

    override val sampleRate: Double = SampleRate.toDouble()

    private var bufferCount = 0
    @Volatile private var requestedBufferCount = 0
    private var ring: FloatRingBuffer? = null
    private var worker: AudioWorker? = null

    override fun activate() = Unit

    override fun open(bufferTimeInMilliseconds: Double) {
        bufferCount = (bufferTimeInMilliseconds * SampleRate / 1000 / BufferSize).toInt()
            .coerceAtLeast(2)
        ring = FloatRingBuffer(BufferSize * bufferCount)
        worker = AudioWorker(this, SampleRate, BufferSize)
        (ready as GpEventEmitter).trigger()
    }

    override fun destroy() {
        worker?.close()
        worker = null
        ring?.clear()
    }

    override fun play() {
        requestBuffers()
        worker?.play()
    }

    override fun pause() {
        worker?.pause()
    }

    override fun addSamples(samples: Float32Array) {
        ring?.write(samples)
        requestedBufferCount--
    }

    override fun resetSamples() {
        ring?.clear()
    }

    private fun requestBuffers() {
        val ring = this.ring ?: return
        val halfBufferCount = bufferCount / 2
        val halfSamples = halfBufferCount * BufferSize
        val bufferedSamples = ring.count + requestedBufferCount * BufferSize
        if (bufferedSamples < halfSamples) {
            for (i in 0 until halfBufferCount) {
                (sampleRequest as GpEventEmitter).trigger()
                requestedBufferCount++
            }
        }
    }

    internal fun onSamplesPlayed(samples: Int) {
        (samplesPlayed as GpEventEmitterOfT<Double>).trigger(samples.toDouble())
    }

    internal fun read(buffer: FloatArray, offset: Int, sampleCount: Int): Int {
        val ring = this.ring ?: return 0
        val actual = ring.read(buffer, offset, min(sampleCount, ring.count))
        requestBuffers()
        return actual
    }

    override val ready: IEventEmitter = GpEventEmitter()
    override val samplesPlayed: IEventEmitterOfT<Double> = GpEventEmitterOfT()
    override val sampleRequest: IEventEmitter = GpEventEmitter()

    override suspend fun enumerateOutputDevices(): alphaTab.collections.List<ISynthOutputDevice> =
        alphaTab.collections.List()

    override suspend fun setOutputDevice(device: ISynthOutputDevice?) = Unit

    override suspend fun getOutputDevice(): ISynthOutputDevice? = null

    private companion object {
        const val BufferSize = 4096
        const val SampleRate = 44100
    }
}

/** A fixed-capacity ring buffer of interleaved float samples. */
private class FloatRingBuffer(capacity: Int) {
    private val data = FloatArray(capacity)
    private var readIndex = 0
    private var writeIndex = 0

    @Volatile
    var count = 0
        private set

    @Synchronized
    fun write(samples: Float32Array) {
        val iterator = samples.iterator()
        while (iterator.hasNext()) {
            if (count >= data.size) {
                readIndex++
                if (readIndex >= data.size) readIndex = 0
                count--
            }
            data[writeIndex] = iterator.next()
            writeIndex++
            if (writeIndex >= data.size) writeIndex = 0
            count++
        }
    }

    @Synchronized
    fun read(out: FloatArray, offset: Int, max: Int): Int {
        val n = minOf(max, count)
        for (i in 0 until n) {
            out[offset + i] = data[readIndex]
            readIndex++
            if (readIndex >= data.size) readIndex = 0
        }
        count -= n
        return n
    }

    @Synchronized
    fun clear() {
        readIndex = 0
        writeIndex = 0
        count = 0
    }
}

/** Writes synthesized samples to the AudioTrack and reports played frames. */
private class AudioWorker(
    private val output: GpAudioOutput,
    sampleRate: Int,
    bufferSizeInSamples: Int
) {
    private var updateSchedule: ScheduledFuture<*>? = null
    private val track: AudioTrack
    private var writeThread: Thread? = null
    private val buffer: FloatArray
    @Volatile private var stopped = false
    private val playingSemaphore = Semaphore(1)
    private val updateTimer: ScheduledExecutorService

    init {
        val bufferSizeInBytes = bufferSizeInSamples * 4
        buffer = FloatArray(bufferSizeInSamples)
        track = AudioTrack(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build(),
            AudioFormat.Builder()
                .setSampleRate(sampleRate)
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .build(),
            bufferSizeInBytes,
            AudioTrack.MODE_STREAM,
            AudioManager.AUDIO_SESSION_ID_GENERATE
        )
        track.positionNotificationPeriod = bufferSizeInSamples
        playingSemaphore.acquire()
        updateTimer = java.util.concurrent.Executors.newScheduledThreadPool(1) { r ->
            Thread(r, "DGuitarAudioTimer").apply { priority = Thread.NORM_PRIORITY }
        }
        writeThread = Thread { writeSamples() }.apply {
            name = "DGuitarAudioWriter"
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    private fun writeSamples() {
        while (!stopped) {
            try {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    val samplesFromBuffer = output.read(buffer, 0, buffer.size)
                    if (previousPosition == -1) {
                        previousPosition = track.playbackHeadPosition
                        startPosition = previousPosition
                        track.getTimestamp(timestamp)
                    }
                    val silenceFloats = buffer.size - samplesFromBuffer
                    if (silenceFloats > 0) {
                        buffer.fill(0f, samplesFromBuffer, buffer.size)
                    }
                    val floatsWritten = track.write(buffer, 0, buffer.size, AudioTrack.WRITE_BLOCKING)
                    if (floatsWritten > 0) {
                        val realFloatsWritten = min(floatsWritten, samplesFromBuffer)
                        val silenceFloatsWritten = floatsWritten - realFloatsWritten
                        totalFramesWrittenToTrack.addAndGet((floatsWritten / 2).toLong())
                        if (silenceFloatsWritten > 0) {
                            silenceFramesWrittenToTrack.addAndGet((silenceFloatsWritten / 2).toLong())
                        }
                    }
                } else {
                    playingSemaphore.acquire()
                    playingSemaphore.release()
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                break
            }
        }
    }

    fun close() {
        stopped = true
        playingSemaphore.release()
        track.stop()
        writeThread?.interrupt()
        writeThread?.join()
        track.release()
        updateTimer.shutdown()
    }

    fun play() {
        if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
            previousPosition = -1
            startPosition = -1
            totalFramesWrittenToTrack.set(0)
            silenceFramesWrittenToTrack.set(0)
            silenceFramesAccountedAsPlayed = 0
            lastTimestampUpdateNanos = -1L
            timestamp.nanoTime = 0
            timestamp.framePosition = 0
            track.play()
            stopped = false
            updateSchedule = updateTimer.scheduleWithFixedDelay(
                { onUpdatePlayedSamples() },
                0L, 50L, TimeUnit.MILLISECONDS
            )
            playingSemaphore.release()
        }
    }

    fun pause() {
        if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
            track.pause()
            playingSemaphore.acquire()
            updateSchedule?.cancel(true)
        }
    }

    @Volatile private var previousPosition = -1
    @Volatile private var startPosition = -1
    private val totalFramesWrittenToTrack = AtomicLong(0)
    private val silenceFramesWrittenToTrack = AtomicLong(0)
    private var silenceFramesAccountedAsPlayed = 0L
    private val timestamp = AudioTimestamp()
    private var lastTimestampUpdateNanos = -1L

    private fun onUpdatePlayedSamples() {
        val now = System.nanoTime()
        val sinceUpdateMs = if (lastTimestampUpdateNanos == -1L) Long.MAX_VALUE
        else (now - lastTimestampUpdateNanos) / 1_000_000L
        if (sinceUpdateMs >= 10_000L) {
            if (track.getTimestamp(timestamp)) {
                lastTimestampUpdateNanos = now
            } else {
                timestamp.nanoTime = 0
                timestamp.framePosition = 0
            }
        }

        var samplePosition = track.playbackHeadPosition
        if (timestamp.nanoTime > 0) {
            samplePosition = (timestamp.framePosition +
                (System.nanoTime() - timestamp.nanoTime) * track.sampleRate / 1e9).toInt()
        }

        if (previousPosition == -1) return

        val rawDelta = samplePosition - previousPosition
        if (rawDelta < 0) return
        previousPosition = samplePosition

        val silenceWritten = silenceFramesWrittenToTrack.get()
        if (silenceWritten == 0L) {
            if (rawDelta > 0) output.onSamplesPlayed(rawDelta)
            return
        }

        val totalWritten = totalFramesWrittenToTrack.get()
        val realWritten = totalWritten - silenceWritten
        val headFromStart = (samplePosition - startPosition).toLong()
        val silencePlayedCum = maxOf(0L, headFromStart - realWritten)
        val silenceCrossedThisTick = silencePlayedCum - silenceFramesAccountedAsPlayed
        silenceFramesAccountedAsPlayed = silencePlayedCum

        val realDelta = rawDelta.toLong() - silenceCrossedThisTick
        if (realDelta > 0) output.onSamplesPlayed(realDelta.toInt())
    }
}

/** Minimal `IEventEmitter` implementation. */
private class GpEventEmitter : IEventEmitter {
    private val listeners = ArrayList<() -> Unit>()

    override fun on(value: () -> Unit): () -> Unit {
        listeners.add(value)
        return { off(value) }
    }

    override fun off(value: () -> Unit) {
        listeners.remove(value)
    }

    fun trigger() {
        listeners.toList().forEach { it() }
    }
}

/** Minimal `IEventEmitterOfT<T>` implementation. */
private class GpEventEmitterOfT<T> : IEventEmitterOfT<T> {
    private val listeners = ArrayList<(T) -> Unit>()

    override fun on(value: (T) -> Unit): () -> Unit {
        listeners.add(value)
        return { off(value) }
    }

    override fun off(value: (T) -> Unit) {
        listeners.remove(value)
    }

    fun trigger(arg: T) {
        listeners.toList().forEach { it(arg) }
    }
}
