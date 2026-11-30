package apk.mavier.dguitar.core.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Fallback drum voice used when no percussion SoundFont is available or a
 * pattern asks for a note the kit does not contain. It synthesizes the General
 * MIDI notes used by the built-in patterns (kick, snare, hats, cymbals, toms).
 */
class SyntheticDrumVoice(
    note: Int,
    velocity: Int,
    private val outputRate: Int = 44100
) : PlayableVoice {

    private val kind = kindFor(note)
    private val gain = (velocity.coerceIn(0, 127) / 127f) * 0.9f
    private val decay = exp(-1.0 / (kind.decaySeconds * outputRate)).toFloat()
    private val maxSamples = (outputRate * kind.maxSeconds).toInt()
    private val toneHz = toneFor(note, kind)

    private var envelope = 1f
    private var age = 0
    private var phase = 0.0
    private var noiseSeed = ((note * 1103515245L + velocity * 12345L + 1L) and 0x7fffffffL)
    private var highPassInput = 0f
    private var highPassOutput = 0f

    override val ageSamples: Long
        get() = age.toLong()

    override val finished: Boolean
        get() = age >= maxSamples || envelope < 0.0005f

    override fun next(): Float {
        if (finished) return 0f
        val sample = when (kind) {
            Kind.KICK -> kick()
            Kind.SNARE -> snare()
            Kind.CLOSED_HAT, Kind.OPEN_HAT -> hat()
            Kind.CRASH -> crash()
            Kind.RIDE -> ride()
            Kind.TOM -> tom()
            Kind.CLICK -> click()
        }
        age++
        envelope *= decay
        return sample * envelope * gain
    }

    private fun kick(): Float {
        val seconds = age.toDouble() / outputRate
        val frequency = 42.0 + 130.0 * exp(-seconds * 26.0)
        phase += frequency / outputRate
        val body = sin(TWO_PI * phase)
        val transient = if (age < 60) noise() * 0.45f else 0f
        return (body * 0.95 + transient).toFloat()
    }

    private fun snare(): Float {
        phase += 185.0 / outputRate
        val tone = sin(TWO_PI * phase) * 0.34
        val noise = highPass(0.28f) * 1.15f
        return (noise + tone).toFloat()
    }

    private fun hat(): Float =
        (highPass(0.86f) * 1.35f)

    private fun crash(): Float =
        (highPass(0.62f) * 1.5f)

    private fun ride(): Float {
        phase += 470.0 / outputRate
        val tone = sin(TWO_PI * phase) * 0.22
        return (highPass(0.58f) * 0.75f + tone).toFloat()
    }

    private fun tom(): Float {
        val seconds = age.toDouble() / outputRate
        val frequency = toneHz * (1.0 + 0.34 * exp(-seconds * 24.0))
        phase += frequency / outputRate
        val body = sin(TWO_PI * phase) * 0.85
        val transient = if (age < 50) noise() * 0.18f else 0f
        return (body + transient).toFloat()
    }

    private fun click(): Float =
        if (age < 40) noise() else 0f

    private fun highPass(alpha: Float): Float {
        val input = noise()
        val output = alpha * (highPassOutput + input - highPassInput)
        highPassInput = input
        highPassOutput = output
        return output
    }

    private fun noise(): Float {
        noiseSeed = (noiseSeed * 1103515245L + 12345L) and 0x7fffffffL
        return noiseSeed / 1073741824f - 1f
    }

    private fun toneFor(note: Int, kind: Kind): Double {
        if (kind != Kind.TOM) return 0.0
        return when (note) {
            41 -> 82.0
            43 -> 98.0
            45 -> 116.0
            47 -> 138.0
            48 -> 160.0
            50 -> 184.0
            else -> 120.0
        }
    }

    private fun kindFor(note: Int): Kind = when (note) {
        35, 36 -> Kind.KICK
        37 -> Kind.CLICK
        38, 39, 40 -> Kind.SNARE
        42, 44 -> Kind.CLOSED_HAT
        46 -> Kind.OPEN_HAT
        49, 52, 55, 57 -> Kind.CRASH
        51, 53, 59 -> Kind.RIDE
        41, 43, 45, 47, 48, 50 -> Kind.TOM
        else -> Kind.CLICK
    }

    private enum class Kind(val maxSeconds: Double, val decaySeconds: Double) {
        KICK(0.7, 0.30),
        SNARE(0.45, 0.14),
        CLOSED_HAT(0.16, 0.035),
        OPEN_HAT(1.0, 0.32),
        CRASH(2.2, 0.65),
        RIDE(1.4, 0.45),
        TOM(0.7, 0.22),
        CLICK(0.12, 0.03)
    }

    private companion object {
        const val TWO_PI = 2.0 * PI
    }
}
