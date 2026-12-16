package apk.mavier.dguitar.presentation.theme

object NoteColorProvider {

    const val NEUTRAL_FILL = 0xFFF3EFE6.toInt()
    const val NEUTRAL_TEXT = 0xFF161616.toInt()
    const val ATTENUATED_FILL = 0xFF9E9AA4.toInt()
    const val NEUTRAL_TEXT_LIGHT = 0xFFBDB7C8.toInt()

    /**
     * One colour per pitch class, inspired by the classic note-colour chart:
     * C red, D orange, E yellow, F green, G teal, A blue, B purple, with
     * distinct shades for the accidentals.
     */
    private val NOTE_PALETTE = intArrayOf(
        0xFFE53935.toInt(), // C  rojo
        0xFFD81B60.toInt(), // C# / Db
        0xFFFB8C00.toInt(), // D  naranja
        0xFFE65100.toInt(), // D# / Eb
        0xFFFDD835.toInt(), // E  amarillo
        0xFF43A047.toInt(), // F  verde
        0xFF2E7D32.toInt(), // F# / Gb
        0xFF00897B.toInt(), // G  verde azulado
        0xFF00ACC1.toInt(), // G# / Ab
        0xFF1E88E5.toInt(), // A  azul
        0xFF3949AB.toInt(), // A# / Bb
        0xFF8E24AA.toInt()  // B  morado
    )

    fun noteColor(pitchClass: Int): Int {
        val pc = ((pitchClass % 12) + 12) % 12
        return NOTE_PALETTE[pc]
    }

    fun textColorFor(fill: Int): Int {
        val red = (fill shr 16) and 0xFF
        val green = (fill shr 8) and 0xFF
        val blue = fill and 0xFF
        val luminance = (0.299 * red + 0.587 * green + 0.114 * blue) / 255.0
        return if (luminance > 0.62) NEUTRAL_TEXT else 0xFFFFFFFF.toInt()
    }
}
