package apk.mavier.dguitar.domain.model

enum class StrumDirection {
    DOWN,
    UP,
    MUTE,
    REST
}

/** One stroke of a strumming pattern on the pattern's own grid. */
data class StrumStroke(
    val step: Int,
    val direction: StrumDirection,
    val accent: Boolean = false
)

/**
 * A strumming pattern expressed on a subdivision grid. [beatsPerBar] is the
 * felt pulse count (4, 3 or 6) and must match the song meter.
 */
data class StrumPattern(
    val id: String,
    val name: String,
    val beatsPerBar: Int,
    val subdivisionsPerBeat: Int,
    val strokes: List<StrumStroke>
) {
    init {
        require(id.isNotBlank()) { "El rasgueo necesita un id" }
        require(name.isNotBlank()) { "El rasgueo necesita un nombre" }
        require(beatsPerBar > 0) { "El rasgueo necesita compás" }
        require(subdivisionsPerBeat > 0) { "El rasgueo necesita subdivisiones" }
        strokes.forEach { stroke ->
            require(stroke.step in 0 until stepsPerBar) {
                "Paso de rasgueo fuera del compás: ${stroke.step}"
            }
        }
    }

    val stepsPerBar: Int
        get() = beatsPerBar * subdivisionsPerBeat

    fun stepUnitMs(bpm: Int): Double =
        60_000.0 / bpm.coerceAtLeast(1) / subdivisionsPerBeat

    fun offsetMs(stroke: StrumStroke, bpm: Int): Long =
        (stroke.step * stepUnitMs(bpm)).toLong()

    fun barDurationMs(bpm: Int): Long =
        (beatsPerBar * 60_000.0 / bpm.coerceAtLeast(1)).toLong()

    fun strokeAt(step: Int): StrumStroke? = strokes.firstOrNull { it.step == step }
}

object StrumPatterns {

    const val CUSTOM_PREFIX = "custom-"

    private fun stroke(
        step: Int,
        direction: StrumDirection,
        accent: Boolean = false
    ): StrumStroke = StrumStroke(step, direction, accent)

    private fun down(step: Int, accent: Boolean = false) =
        stroke(step, StrumDirection.DOWN, accent)

    private fun up(step: Int, accent: Boolean = false) =
        stroke(step, StrumDirection.UP, accent)

    private fun mute(step: Int) = stroke(step, StrumDirection.MUTE)

    val popBasic = StrumPattern(
        id = "strum_pop",
        name = "Pop",
        beatsPerBar = 4,
        subdivisionsPerBeat = 2,
        strokes = listOf(
            down(0, accent = true),
            down(2),
            up(3),
            up(5),
            down(6),
            up(7)
        )
    )

    val popSixteenths = StrumPattern(
        id = "strum_pop_16",
        name = "Pop 16",
        beatsPerBar = 4,
        subdivisionsPerBeat = 4,
        strokes = listOf(
            down(0, accent = true),
            down(2),
            up(3),
            down(4),
            down(6),
            up(7),
            down(8),
            down(10),
            up(11),
            down(12),
            down(14),
            up(15)
        )
    )

    val rock = StrumPattern(
        id = "strum_rock",
        name = "Rock",
        beatsPerBar = 4,
        subdivisionsPerBeat = 2,
        strokes = listOf(
            down(0, accent = true),
            down(2),
            up(3),
            down(4, accent = true),
            down(6),
            up(7)
        )
    )

    val ballad = StrumPattern(
        id = "strum_ballad",
        name = "Balada",
        beatsPerBar = 4,
        subdivisionsPerBeat = 2,
        strokes = listOf(
            down(0, accent = true),
            down(2),
            down(4),
            down(6)
        )
    )

    val halfTime = StrumPattern(
        id = "strum_half_time",
        name = "Medio tiempo",
        beatsPerBar = 4,
        subdivisionsPerBeat = 2,
        strokes = listOf(
            down(0, accent = true),
            up(3),
            down(4),
            down(6)
        )
    )

    val reggae = StrumPattern(
        id = "strum_reggae",
        name = "Reggae",
        beatsPerBar = 4,
        subdivisionsPerBeat = 2,
        strokes = listOf(
            up(1),
            up(3),
            up(5),
            up(7)
        )
    )

    val funk = StrumPattern(
        id = "strum_funk",
        name = "Funk",
        beatsPerBar = 4,
        subdivisionsPerBeat = 4,
        strokes = listOf(
            mute(0),
            up(1),
            mute(2),
            up(3),
            down(4, accent = true),
            up(5),
            mute(6),
            up(7),
            mute(8),
            up(9),
            mute(10),
            up(11),
            down(12, accent = true),
            up(13),
            mute(14),
            up(15)
        )
    )

    val waltz = StrumPattern(
        id = "strum_waltz",
        name = "Vals 3/4",
        beatsPerBar = 3,
        subdivisionsPerBeat = 2,
        strokes = listOf(
            down(0, accent = true),
            down(2),
            down(4)
        )
    )

    val balladThreeFour = StrumPattern(
        id = "strum_ballad_34",
        name = "Balada 3/4",
        beatsPerBar = 3,
        subdivisionsPerBeat = 2,
        strokes = listOf(
            down(0, accent = true),
            up(1),
            down(2),
            up(3),
            down(4),
            up(5)
        )
    )

    val balladSixEight = StrumPattern(
        id = "strum_ballad_68",
        name = "Balada 6/8",
        beatsPerBar = 6,
        subdivisionsPerBeat = 1,
        strokes = listOf(
            down(0, accent = true),
            down(2),
            up(3),
            up(5)
        )
    )

    val folkSixEight = StrumPattern(
        id = "strum_folk_68",
        name = "Folk 6/8",
        beatsPerBar = 6,
        subdivisionsPerBeat = 1,
        strokes = listOf(
            down(0, accent = true),
            up(1),
            down(2),
            up(3),
            down(4),
            up(5)
        )
    )

    val all: List<StrumPattern> = listOf(
        popBasic,
        popSixteenths,
        rock,
        ballad,
        halfTime,
        reggae,
        funk,
        waltz,
        balladThreeFour,
        balladSixEight,
        folkSixEight
    )

    fun find(id: String?): StrumPattern? = all.firstOrNull { it.id == id }

    fun forMeter(meter: SongMeter): List<StrumPattern> =
        all.filter { it.beatsPerBar == meter.beatsPerBar }

    fun defaultFor(meter: SongMeter): StrumPattern? =
        forMeter(meter).firstOrNull()

    /**
     * Grid used by the "simple" editor: eighth notes in 4/4 and 3/4, and one
     * step per eighth-note pulse in 6/8.
     */
    fun simpleSubdivisions(meter: SongMeter): Int =
        if (meter == SongMeter.SIX_EIGHT) 1 else 2

    fun simpleStepCount(meter: SongMeter): Int =
        meter.beatsPerBar * simpleSubdivisions(meter)

    fun isCustom(pattern: StrumPattern): Boolean =
        pattern.id.startsWith(CUSTOM_PREFIX)

    fun newCustomId(): String = CUSTOM_PREFIX + java.util.UUID.randomUUID()
}
