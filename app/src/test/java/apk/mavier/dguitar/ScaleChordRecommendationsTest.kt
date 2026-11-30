package apk.mavier.dguitar

import apk.mavier.dguitar.domain.model.Chords
import apk.mavier.dguitar.domain.model.RecommendationKind
import apk.mavier.dguitar.domain.model.ScaleChordRecommendations
import apk.mavier.dguitar.domain.model.Scales
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScaleChordRecommendationsTest {

    @Test
    fun majorScaleReturnsTheSevenDiatonicChords() {
        val suggestions = ScaleChordRecommendations.recommendations(Scales.MAJOR, 0)

        assertEquals(7, suggestions.size)
        assertEquals(
            listOf(0, 2, 4, 5, 7, 9, 11),
            suggestions.map { it.rootPc }
        )
        assertEquals(
            listOf("I", "ii", "iii", "IV", "V", "vi", "vii°"),
            suggestions.map { it.degreeLabel }
        )
        assertEquals(Chords.MAJOR, suggestions[0].quality)
        assertEquals(Chords.MINOR, suggestions[1].quality)
        assertEquals(Chords.DIMINISHED, suggestions[6].quality)
    }

    @Test
    fun naturalMinorReturnsItsDiatonicChords() {
        val suggestions = ScaleChordRecommendations.recommendations(
            Scales.NATURAL_MINOR,
            9
        )

        assertEquals(7, suggestions.size)
        assertEquals(
            listOf(9, 11, 0, 2, 4, 5, 7),
            suggestions.map { it.rootPc }
        )
        assertEquals(
            listOf("i", "ii°", "III", "iv", "v", "VI", "VII"),
            suggestions.map { it.degreeLabel }
        )
    }

    @Test
    fun minorPentatonicKeepsChordsWhoseRootsAreInTheScale() {
        val suggestions = ScaleChordRecommendations.recommendations(
            Scales.PENTATONIC_MINOR,
            9
        )

        assertEquals(
            listOf(9, 0, 2, 4, 7),
            suggestions.map { it.rootPc }
        )
        assertEquals(
            listOf("1", "b3", "4", "5", "b7"),
            suggestions.map { it.degreeLabel }
        )
        assertTrue(suggestions.all { it.kind == RecommendationKind.SCALE_FIT })
        assertTrue(suggestions.first().fit >= suggestions.last().fit)
        assertFalse(suggestions.any { it.rootPc == 11 })
        assertFalse(suggestions.any { it.rootPc == 5 })
    }

    @Test
    fun bluesScaleReturnsTheIdiomaticDominantChords() {
        val suggestions = ScaleChordRecommendations.recommendations(
            Scales.BLUES_MINOR,
            9
        )

        assertEquals(
            listOf(9, 2, 4, 0, 7),
            suggestions.map { it.rootPc }
        )
        assertEquals(
            listOf("I7", "IV7", "V7", "bIII", "bVII"),
            suggestions.map { it.degreeLabel }
        )
        assertEquals(Chords.DOMINANT_7, suggestions[0].quality)
        assertEquals(Chords.DOMINANT_7, suggestions[1].quality)
        assertEquals(Chords.MAJOR, suggestions[3].quality)
        assertTrue(suggestions.all { it.kind == RecommendationKind.BLUES })
    }

    @Test
    fun exoticScaleFallsBackToFitScoring() {
        val scale = Scales.WHOLE_TONE
        val suggestions = ScaleChordRecommendations.recommendations(scale, 0)
        val scalePcs = scale.pitchClasses(0)

        assertTrue(suggestions.isNotEmpty())
        assertTrue(suggestions.all { it.kind == RecommendationKind.SCALE_FIT })
        assertTrue(suggestions.all { it.rootPc in scalePcs })
        assertTrue(suggestions.all { it.fit >= 2 })
    }
}
