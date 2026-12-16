package apk.mavier.dguitar.domain.model

/**
 * General MIDI percussion notes used by the built-in patterns. The bundled drum
 * SoundFont follows the GM mapping (bank 128, program 0).
 */
object DrumNotes {
    const val KICK = 36
    const val SIDE_STICK = 37
    const val SNARE = 38
    const val CLAP = 39
    const val PEDAL_HAT = 44
    const val LOW_TOM = 45
    const val CLOSED_HAT = 42
    const val OPEN_HAT = 46
    const val MID_TOM = 47
    const val HIGH_TOM = 50
    const val CRASH = 49
    const val RIDE = 51
}

/** One drum stroke on a 16-step (sixteenth-note) bar grid. */
data class DrumHit(
    val step: Int,
    val note: Int,
    val velocity: Int = DEFAULT_VELOCITY
) {
    init {
        require(step in 0 until DrumPattern.STEPS_PER_BAR) {
            "Paso de batería fuera del compás: $step"
        }
        require(velocity in 0..127) { "Velocidad de batería inválida: $velocity" }
    }

    companion object {
        const val DEFAULT_VELOCITY = 100
    }
}

/** A one-bar pop/rock drum pattern written on a sixteenth-note grid. */
data class DrumPattern(
    val id: String,
    val name: String,
    val hits: List<DrumHit>,
    val stepsPerBar: Int = STEPS_PER_BAR,
    val beatsPerBar: Int = BEATS_PER_BAR
) {
    init {
        require(id.isNotBlank()) { "El patrón necesita un id" }
        require(name.isNotBlank()) { "El patrón necesita un nombre" }
        require(hits.isNotEmpty()) { "El patrón no tiene golpes" }
        require(beatsPerBar > 0) { "El patrón necesita compás" }
        require(stepsPerBar in 1..STEPS_PER_BAR) {
            "El patrón tiene pasos fuera del compás: $stepsPerBar"
        }
        require(hits.all { it.step < stepsPerBar }) {
            "Hay golpes fuera de los pasos del patrón"
        }
    }

    fun hitsAt(step: Int): List<DrumHit> = hits.filter { it.step == step }

    companion object {
        const val STEPS_PER_BAR = 16
        const val STEPS_PER_BEAT = 4
        const val BEATS_PER_BAR = 4

        fun stepDurationMs(bpm: Int): Double =
            60_000.0 / bpm.coerceAtLeast(1) / STEPS_PER_BEAT

        fun offsetMs(step: Int, bpm: Int): Long =
            (step.coerceIn(0, STEPS_PER_BAR - 1) * stepDurationMs(bpm)).toLong()
    }
}

/**
 * Built-in pop/rock patterns. Each pattern is one bar long and repeats with the
 * progression; the improvisation playback schedules it once per bar.
 */
object DrumPatterns {

    private const val ACCENT = 112
    private const val NORMAL = 92
    private const val SOFT = 72
    private const val GHOST = 60

    val popBasic = pattern(
        id = "pop_basic",
        name = "Pop básico",
        kicks(0, 8),
        snares(4, 12),
        hats8()
    )

    val popSixteenths = pattern(
        id = "pop_sixteenths",
        name = "Pop 16",
        kicks(0, 8, 11),
        snares(4, 12),
        hats16(),
        openHat(14)
    )

    val popBallad = pattern(
        id = "pop_ballad",
        name = "Balada",
        kicks(0, 8),
        snares(4, 12),
        snare(7, GHOST),
        rides8(SOFT),
        crash(0, SOFT)
    )

    val popRock = pattern(
        id = "pop_rock",
        name = "Pop rock",
        kicks(0, 3, 8, 10),
        snares(4, 12),
        hats8(),
        openHat(14)
    )

    val rockBasic = pattern(
        id = "rock_basic",
        name = "Rock básico",
        kicks(0, 8, 10),
        snares(4, 12),
        hats8(),
        crash(0)
    )

    val rockDriving = pattern(
        id = "rock_driving",
        name = "Rock driving",
        kicks(0, 6, 8, 14),
        snares(4, 12),
        hats8(),
        crash(0)
    )

    val rockSixteenths = pattern(
        id = "rock_sixteenths",
        name = "Rock 16",
        kicks(0, 3, 8, 11),
        snares(4, 12),
        hats16(),
        crash(0)
    )

    val halfTime = pattern(
        id = "half_time",
        name = "Medio tiempo",
        kicks(0, 8),
        snare(8, ACCENT),
        hats8(),
        crash(0)
    )

    val waltz = DrumPattern(
        id = "waltz_34",
        name = "Vals 3/4",
        hits = listOf(
            hit(0, DrumNotes.KICK, ACCENT),
            hit(0, DrumNotes.CLOSED_HAT, NORMAL),
            hit(4, DrumNotes.SNARE, NORMAL),
            hit(4, DrumNotes.CLOSED_HAT, NORMAL),
            hit(8, DrumNotes.SNARE, SOFT),
            hit(8, DrumNotes.CLOSED_HAT, NORMAL)
        ),
        stepsPerBar = 12,
        beatsPerBar = 3
    )

    val balladThreeFour = DrumPattern(
        id = "ballad_34",
        name = "Balada 3/4",
        hits = listOf(
            hit(0, DrumNotes.KICK, ACCENT),
            hit(0, DrumNotes.CRASH, SOFT),
            hit(2, DrumNotes.CLOSED_HAT, SOFT),
            hit(4, DrumNotes.SNARE, NORMAL),
            hit(4, DrumNotes.CLOSED_HAT, NORMAL),
            hit(6, DrumNotes.CLOSED_HAT, SOFT),
            hit(8, DrumNotes.SNARE, SOFT),
            hit(8, DrumNotes.CLOSED_HAT, NORMAL),
            hit(10, DrumNotes.CLOSED_HAT, SOFT)
        ),
        stepsPerBar = 12,
        beatsPerBar = 3
    )

    val balladSixEight = DrumPattern(
        id = "ballad_68",
        name = "Balada 6/8",
        hits = listOf(
            hit(0, DrumNotes.KICK, ACCENT),
            hit(0, DrumNotes.CRASH, SOFT),
            hit(2, DrumNotes.CLOSED_HAT, NORMAL),
            hit(4, DrumNotes.CLOSED_HAT, SOFT),
            hit(6, DrumNotes.SNARE, ACCENT),
            hit(6, DrumNotes.CLOSED_HAT, NORMAL),
            hit(8, DrumNotes.CLOSED_HAT, SOFT),
            hit(10, DrumNotes.CLOSED_HAT, NORMAL)
        ),
        stepsPerBar = 12,
        beatsPerBar = 6
    )

    val all: List<DrumPattern> = listOf(
        popBasic,
        popSixteenths,
        popBallad,
        popRock,
        rockBasic,
        rockDriving,
        rockSixteenths,
        halfTime,
        waltz,
        balladThreeFour,
        balladSixEight
    )

    fun find(id: String?): DrumPattern? = all.firstOrNull { it.id == id }

    fun default(): DrumPattern = popBasic

    fun forMeter(meter: SongMeter): List<DrumPattern> =
        all.filter {
            it.stepsPerBar == meter.sixteenthsPerBar &&
                it.beatsPerBar == meter.beatsPerBar
        }

    fun defaultFor(meter: SongMeter): DrumPattern? =
        forMeter(meter).firstOrNull() ?: default()

    private fun pattern(
        id: String,
        name: String,
        vararg parts: List<DrumHit>
    ): DrumPattern = DrumPattern(id, name, parts.flatMap { it })

    private fun hit(step: Int, note: Int, velocity: Int = NORMAL): DrumHit =
        DrumHit(step, note, velocity)

    private fun kicks(vararg steps: Int): List<DrumHit> =
        steps.map { hit(it, DrumNotes.KICK, ACCENT) }

    private fun snares(vararg steps: Int): List<DrumHit> =
        steps.map { hit(it, DrumNotes.SNARE, ACCENT) }

    private fun snare(step: Int, velocity: Int): List<DrumHit> =
        listOf(hit(step, DrumNotes.SNARE, velocity))

    private fun hats8(): List<DrumHit> =
        (0 until DrumPattern.STEPS_PER_BAR step 2).map { step ->
            hit(
                step,
                DrumNotes.CLOSED_HAT,
                if (step % 4 == 0) ACCENT else NORMAL
            )
        }

    private fun hats16(): List<DrumHit> =
        (0 until DrumPattern.STEPS_PER_BAR).map { step ->
            hit(
                step,
                DrumNotes.CLOSED_HAT,
                when {
                    step % 4 == 0 -> ACCENT
                    step % 2 == 0 -> NORMAL
                    else -> SOFT
                }
            )
        }

    private fun openHat(step: Int): List<DrumHit> =
        listOf(hit(step, DrumNotes.OPEN_HAT, NORMAL))

    private fun rides8(velocity: Int): List<DrumHit> =
        (0 until DrumPattern.STEPS_PER_BAR step 2).map { step ->
            hit(step, DrumNotes.RIDE, velocity)
        }

    private fun crash(step: Int, velocity: Int = ACCENT): List<DrumHit> =
        listOf(hit(step, DrumNotes.CRASH, velocity))
}
