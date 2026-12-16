package apk.mavier.dguitar.domain.model

enum class ScaleFamily {
    PENTATONIC_BLUES,
    MAJOR_MINOR,
    MODES,
    BEBOP_SYMMETRIC,
    ALTERED_DERIVED,
    EXOTIC
}

object ScaleFamilies {

    val all: List<ScaleFamily> = ScaleFamily.values().toList()

    fun of(scale: ScaleMode): ScaleFamily = when (scale) {
        Scales.PENTATONIC_MINOR,
        Scales.PENTATONIC_MAJOR,
        Scales.BLUES_MINOR,
        Scales.BLUES_MAJOR,
        Scales.PENTATONIC_MINOR_6,
        Scales.PENTATONIC_MINOR_9,
        Scales.PENTATONIC_DOMINANT,
        Scales.PENTATONIC_PHRYGIAN,
        Scales.VOODOO,
        Scales.BLUES_MAJOR_FLAT_3 -> ScaleFamily.PENTATONIC_BLUES

        Scales.MAJOR,
        Scales.NATURAL_MINOR,
        Scales.HARMONIC_MINOR,
        Scales.MELODIC_MINOR,
        Scales.HARMONIC_MAJOR,
        Scales.MELODIC_MINOR_B6 -> ScaleFamily.MAJOR_MINOR

        Scales.IONIAN,
        Scales.DORIAN,
        Scales.PHRYGIAN,
        Scales.LYDIAN,
        Scales.MIXOLYDIAN,
        Scales.AEOLIAN,
        Scales.LOCRIAN -> ScaleFamily.MODES

        Scales.BEBOP_DOMINANT,
        Scales.BEBOP_MAJOR,
        Scales.BEBOP_MINOR,
        Scales.CHROMATIC,
        Scales.WHOLE_TONE,
        Scales.DIMINISHED_HALF_WHOLE,
        Scales.DIMINISHED_WHOLE_HALF,
        Scales.AUGMENTED_MAJOR -> ScaleFamily.BEBOP_SYMMETRIC

        Scales.ALTERED,
        Scales.LYDIAN_DOMINANT,
        Scales.MIXOLYDIAN_FLAT_6,
        Scales.IONIAN_SHARP_5,
        Scales.DORIAN_FLAT_2,
        Scales.LYDIAN_SHARP_2,
        Scales.LOCRIAN_SHARP_2,
        Scales.LOCRIAN_N6,
        Scales.MELODIC_MINOR_FLAT_5 -> ScaleFamily.ALTERED_DERIVED

        else -> ScaleFamily.EXOTIC
    }

    fun scales(filter: ScaleFamily?): List<ScaleMode> =
        if (filter == null) Scales.all else Scales.all.filter { of(it) == filter }
}
