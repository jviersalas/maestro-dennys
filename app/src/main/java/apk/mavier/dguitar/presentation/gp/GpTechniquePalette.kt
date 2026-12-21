package apk.mavier.dguitar.presentation.gp

import apk.mavier.dguitar.gp.GpTechnique

/** Colors and short glyphs used to tell techniques apart on the fretboard. */
object GpTechniquePalette {

    fun color(technique: GpTechnique): Int = when (technique) {
        GpTechnique.NORMAL -> 0xFF7C5CFF.toInt()
        GpTechnique.HAMMER_ON -> 0xFF3DDC97.toInt()
        GpTechnique.PULL_OFF -> 0xFF4FC3F7.toInt()
        GpTechnique.SLIDE -> 0xFFFFB74D.toInt()
        GpTechnique.BEND -> 0xFFFF6B6B.toInt()
        GpTechnique.HARMONIC -> 0xFFF5C26B.toInt()
        GpTechnique.VIBRATO -> 0xFFC084FC.toInt()
        GpTechnique.PALM_MUTE -> 0xFF90A4AE.toInt()
        GpTechnique.TAP -> 0xFFFF8A65.toInt()
        GpTechnique.MUTED -> 0xFF8E88A3.toInt()
    }

    fun glyph(technique: GpTechnique): String = when (technique) {
        GpTechnique.NORMAL -> ""
        GpTechnique.HAMMER_ON -> "H"
        GpTechnique.PULL_OFF -> "P"
        GpTechnique.SLIDE -> "/"
        GpTechnique.BEND -> "b"
        GpTechnique.HARMONIC -> "◇"
        GpTechnique.VIBRATO -> "~"
        GpTechnique.PALM_MUTE -> "PM"
        GpTechnique.TAP -> "T"
        GpTechnique.MUTED -> "×"
    }

    fun textColorFor(fill: Int): Int {
        val red = (fill shr 16) and 0xFF
        val green = (fill shr 8) and 0xFF
        val blue = fill and 0xFF
        val luminance = (0.299f * red + 0.587f * green + 0.114f * blue) / 255f
        return if (luminance > 0.62f) 0xFF0E0E14.toInt() else 0xFFFFFFFF.toInt()
    }
}
