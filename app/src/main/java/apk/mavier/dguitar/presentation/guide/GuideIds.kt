package apk.mavier.dguitar.presentation.guide

/**
 * Single source of truth for guide identifiers. The `v1:` prefix lets a guide be
 * re-shown automatically in a future version by bumping its value.
 */
object GuideIds {
    val HOME = GuideId("v1:home")
    val CHORDS = GuideId("v1:chords")
    val SCALES = GuideId("v1:scales")
    val GUIDED_PROGRESSIONS = GuideId("v1:guided_progressions")
    val IMPROVISATION = GuideId("v1:improvisation")
    val SONGBOOK = GuideId("v1:songbook")
    val SONG = GuideId("v1:song")
    val CIRCLE_OF_FIFTHS = GuideId("v1:circle_of_fifths")
    val MODULATION = GuideId("v1:modulation")
    val TUNER = GuideId("v1:tuner")

    val all: List<GuideId> = listOf(
        HOME,
        CHORDS,
        SCALES,
        GUIDED_PROGRESSIONS,
        IMPROVISATION,
        SONGBOOK,
        SONG,
        CIRCLE_OF_FIFTHS,
        MODULATION,
        TUNER
    )
}
