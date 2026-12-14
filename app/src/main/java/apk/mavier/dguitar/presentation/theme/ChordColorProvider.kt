package apk.mavier.dguitar.presentation.theme

object ChordColorProvider {

    fun baseColor(rootPc: Int): Int = NoteColorProvider.noteColor(rootPc)

    /**
     * A legible version of the chord colour for text labels. Keeps the hue
     * but lightens very dark chords so the letter stays readable on dark UI.
     */
    fun labelColor(rootPc: Int): Int {
        val color = baseColor(rootPc)
        val red = (color shr 16) and 0xFF
        val green = (color shr 8) and 0xFF
        val blue = color and 0xFF
        val luminance = (0.299 * red + 0.587 * green + 0.114 * blue) / 255.0
        return if (luminance < 0.34) lighten(color, 0.42f) else color
    }

    fun shadeForRole(color: Int, relativeSemitones: Int): Int {
        val amount = when (((relativeSemitones % 12) + 12) % 12) {
            0 -> 0f
            3, 4 -> 0.30f
            6, 7, 8 -> 0.48f
            9 -> 0.22f
            10, 11 -> 0.16f
            else -> 0.38f
        }
        return lighten(color, amount)
    }

    private fun lighten(color: Int, amount: Float): Int {
        val red = (color shr 16) and 0xFF
        val green = (color shr 8) and 0xFF
        val blue = color and 0xFF
        val newRed = (red + (255 - red) * amount).toInt().coerceIn(0, 255)
        val newGreen = (green + (255 - green) * amount).toInt().coerceIn(0, 255)
        val newBlue = (blue + (255 - blue) * amount).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (newRed shl 16) or (newGreen shl 8) or newBlue
    }
}
