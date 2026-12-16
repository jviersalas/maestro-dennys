package apk.mavier.dguitar

import apk.mavier.dguitar.domain.model.DrumHit
import apk.mavier.dguitar.domain.model.DrumNotes
import apk.mavier.dguitar.domain.model.DrumPattern
import apk.mavier.dguitar.domain.model.DrumPatterns
import apk.mavier.dguitar.domain.model.SongMeter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrumPatternTest {

    @Test
    fun catalogHasPopAndRockPatternsWithUniqueIds() {
        val patterns = DrumPatterns.all

        assertTrue(patterns.size >= 6)
        assertEquals(patterns.size, patterns.map { it.id }.distinct().size)
        assertTrue(patterns.any { it.id.startsWith("pop_") })
        assertTrue(patterns.any { it.id.startsWith("rock_") })
    }

    @Test
    fun everyPatternLivesInsideOneBarAndUsesValidVelocities() {
        DrumPatterns.all.forEach { pattern ->
            assertTrue("${pattern.id} sin golpes", pattern.hits.isNotEmpty())
            pattern.hits.forEach { hit ->
                assertTrue(
                    "${pattern.id}: paso ${hit.step} fuera del compás",
                    hit.step in 0 until DrumPattern.STEPS_PER_BAR
                )
                assertTrue(
                    "${pattern.id}: velocidad ${hit.velocity} inválida",
                    hit.velocity in 1..127
                )
            }
        }
    }

    @Test
    fun everyPatternKeepsTimeWithKickSnareAndCymbal() {
        DrumPatterns.all.forEach { pattern ->
            val notes = pattern.hits.map { it.note }.toSet()
            assertTrue("${pattern.id} sin bombo", DrumNotes.KICK in notes)
            assertTrue("${pattern.id} sin caja", DrumNotes.SNARE in notes)
            val cymbals = setOf(
                DrumNotes.CLOSED_HAT,
                DrumNotes.PEDAL_HAT,
                DrumNotes.OPEN_HAT,
                DrumNotes.CRASH,
                DrumNotes.RIDE
            )
            assertTrue("${pattern.id} sin cimbal", notes.any { it in cymbals })
        }
    }

    @Test
    fun findsPatternsByIdAndTreatsNullAsNoDrums() {
        assertNull(DrumPatterns.find(null))
        assertNull(DrumPatterns.find("does_not_exist"))
        assertNotNull(DrumPatterns.find(DrumPatterns.default().id))
        assertEquals(DrumPatterns.popBasic, DrumPatterns.find("pop_basic"))
    }

    @Test
    fun stepOffsetsFollowTheTempo() {
        assertEquals(125.0, DrumPattern.stepDurationMs(120), 0.0001)
        assertEquals(0L, DrumPattern.offsetMs(0, 120))
        assertEquals(500L, DrumPattern.offsetMs(4, 120))
        assertEquals(1_875L, DrumPattern.offsetMs(15, 120))
        assertEquals(3_750L, DrumPattern.offsetMs(15, 60))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsHitsOutsideTheBar() {
        DrumHit(step = 16, note = DrumNotes.KICK)
    }

    @Test
    fun meterFiltersKeepThreeFourAndSixEightApart() {
        val threeFour = DrumPatterns.forMeter(SongMeter.THREE_FOUR)
        val sixEight = DrumPatterns.forMeter(SongMeter.SIX_EIGHT)
        val fourFour = DrumPatterns.forMeter(SongMeter.FOUR_FOUR)

        assertEquals(listOf("waltz_34", "ballad_34"), threeFour.map { it.id })
        assertEquals(listOf("ballad_68"), sixEight.map { it.id })
        assertTrue(fourFour.all { it.stepsPerBar == 16 })
        assertTrue(fourFour.all { it.beatsPerBar == 4 })
    }
}
