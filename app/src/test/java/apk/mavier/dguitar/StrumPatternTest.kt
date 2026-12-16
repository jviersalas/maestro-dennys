package apk.mavier.dguitar

import apk.mavier.dguitar.domain.model.SongMeter
import apk.mavier.dguitar.domain.model.StrumDirection
import apk.mavier.dguitar.domain.model.StrumPattern
import apk.mavier.dguitar.domain.model.StrumPatterns
import apk.mavier.dguitar.domain.model.StrumStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StrumPatternTest {

    @Test
    fun everyPatternFitsItsGridAndHasUniqueIds() {
        val patterns = StrumPatterns.all

        assertTrue(patterns.size >= 8)
        assertEquals(patterns.size, patterns.map { it.id }.distinct().size)
        patterns.forEach { pattern ->
            assertTrue("${pattern.id} sin golpes", pattern.strokes.isNotEmpty())
            pattern.strokes.forEach { stroke ->
                assertTrue(
                    "${pattern.id}: paso ${stroke.step} fuera del compás",
                    stroke.step in 0 until pattern.stepsPerBar
                )
            }
        }
    }

    @Test
    fun patternsAreAvailableForEveryMeter() {
        SongMeter.values().forEach { meter ->
            assertTrue(
                "Sin rasgueos para ${meter.label}",
                StrumPatterns.forMeter(meter).isNotEmpty()
            )
            assertNotNull(StrumPatterns.defaultFor(meter))
        }
    }

    @Test
    fun findsPatternsByIdAndTreatsUnknownAsNone() {
        assertNull(StrumPatterns.find(null))
        assertNull(StrumPatterns.find("no_existe"))
        assertEquals(StrumPatterns.popBasic, StrumPatterns.find("strum_pop"))
    }

    @Test
    fun eighthNoteGridFollowsTheTempo() {
        val pattern = StrumPatterns.popBasic

        assertEquals(250.0, pattern.stepUnitMs(120), 0.0001)
        assertEquals(500L, pattern.offsetMs(pattern.strokes[1], 120))
        assertEquals(2_000L, pattern.barDurationMs(120))
    }

    @Test
    fun sixEightCountsSixEighthNotePulses() {
        val pattern = StrumPatterns.balladSixEight

        assertEquals(6, pattern.stepsPerBar)
        assertEquals(500.0, pattern.stepUnitMs(120), 0.0001)
        assertEquals(3_000L, pattern.barDurationMs(120))
    }

    @Test
    fun reggaeUsesOnlyUpstrokes() {
        val pattern = StrumPatterns.reggae

        assertTrue(
            pattern.strokes.all { it.direction == StrumDirection.UP }
        )
    }

    @Test
    fun simpleEditorGridFollowsTheMeter() {
        assertEquals(8, StrumPatterns.simpleStepCount(SongMeter.FOUR_FOUR))
        assertEquals(6, StrumPatterns.simpleStepCount(SongMeter.THREE_FOUR))
        assertEquals(6, StrumPatterns.simpleStepCount(SongMeter.SIX_EIGHT))
        assertEquals(2, StrumPatterns.simpleSubdivisions(SongMeter.FOUR_FOUR))
        assertEquals(1, StrumPatterns.simpleSubdivisions(SongMeter.SIX_EIGHT))
    }

    @Test
    fun customIdsAreRecognised() {
        val pattern = StrumPattern(
            id = StrumPatterns.newCustomId(),
            name = "Mío",
            beatsPerBar = 4,
            subdivisionsPerBeat = 2,
            strokes = listOf(StrumStroke(0, StrumDirection.DOWN))
        )

        assertTrue(StrumPatterns.isCustom(pattern))
        assertTrue(!StrumPatterns.isCustom(StrumPatterns.popBasic))
    }
}
