package apk.mavier.dguitar

import apk.mavier.dguitar.domain.model.Chords
import apk.mavier.dguitar.domain.model.GuidedProgressionCatalog
import apk.mavier.dguitar.domain.model.Scales
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidedProgressionCatalogTest {

    private val all = GuidedProgressionCatalog.all()

    @Test
    fun catalogContainsThe120RequestedProgressions() {
        assertEquals(120, all.size)
        assertEquals(120, all.map { it.id }.distinct().size)
    }

    @Test
    fun catalogKeepsTheRequestedGroupsAndBoundaries() {
        assertTrue(all.any { it.id == "rock-1" && it.name == "Rock clásico" })
        assertTrue(all.any { it.id == "rock-20" && it.name == "Rock oscuro" })
        assertTrue(all.any { it.id == "pop-21" && it.name == "Pop estándar" })
        assertTrue(all.any { it.id == "pop-40" && it.name == "Pop retro" })
        assertTrue(all.any { it.id == "blues-41" })
        assertTrue(all.any { it.id == "blues-55" })
        assertTrue(all.any { it.id == "jazz-56" })
        assertTrue(all.any { it.id == "jazz-75" })
        assertTrue(all.any { it.id == "funk-76" })
        assertTrue(all.any { it.id == "funk-90" })
        assertTrue(all.any { it.id == "metal-91" })
        assertTrue(all.any { it.id == "metal-105" })
        assertTrue(all.any { it.id == "latino-106" })
        assertTrue(all.any { it.id == "latino-120" })
    }

    @Test
    fun everyProgressionHasChordsAndBars() {
        all.forEach { progression ->
            assertTrue(
                "${progression.id} debe tener acordes",
                progression.chords.isNotEmpty()
            )
            assertTrue(
                "${progression.id} debe tener compases",
                progression.totalBars > 0
            )
        }
    }

    @Test
    fun minorRockProgressionsUseNaturalMinorOffsets() {
        val rock = all.first { it.id == "rock-5" }

        assertEquals(listOf(0, 10, 8, 10), rock.chords.map { it.offset })
        assertEquals(
            listOf(Chords.MINOR, Chords.MAJOR, Chords.MAJOR, Chords.MAJOR),
            rock.chords.map { it.quality }
        )
        assertEquals(Scales.NATURAL_MINOR, rock.suggestedScale)
    }

    @Test
    fun twelveBarRockAndRollHasTwelveBars() {
        val rock = all.first { it.id == "rock-4" }

        assertEquals(12, rock.chords.size)
        assertEquals(12, rock.totalBars)
    }

    @Test
    fun jazzTwoFiveOneUsesSeventhChords() {
        val jazz = all.first { it.id == "jazz-56" }

        assertEquals(listOf(2, 7, 0), jazz.chords.map { it.offset })
        assertEquals(
            listOf(Chords.MINOR_7, Chords.DOMINANT_7, Chords.MAJOR_7),
            jazz.chords.map { it.quality }
        )
    }

    @Test
    fun flamencoUsesPhrygianDominantScale() {
        val flamenco = all.first { it.id == "latino-106" }

        assertEquals(Scales.PHRYGIAN_DOMINANT, flamenco.suggestedScale)
    }
}
