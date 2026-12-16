package apk.mavier.dguitar

import apk.mavier.dguitar.domain.model.ScaleFamilies
import apk.mavier.dguitar.domain.model.ScaleFamily
import apk.mavier.dguitar.domain.model.Scales
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScaleFamilyTest {

    @Test
    fun everyScaleBelongsToExactlyOneFamily() {
        val grouped = ScaleFamilies.all.flatMap { ScaleFamilies.scales(it) }
        assertEquals(Scales.all.size, grouped.size)
        assertEquals(Scales.all.toSet(), grouped.toSet())
        assertTrue(ScaleFamilies.all.all { ScaleFamilies.scales(it).isNotEmpty() })
    }

    @Test
    fun filterWithoutFamilyReturnsTheWholeCatalog() {
        assertEquals(Scales.all, ScaleFamilies.scales(null))
    }

    @Test
    fun representativeScalesLandInExpectedFamilies() {
        assertEquals(ScaleFamily.PENTATONIC_BLUES, ScaleFamilies.of(Scales.BLUES_MINOR))
        assertEquals(ScaleFamily.MAJOR_MINOR, ScaleFamilies.of(Scales.MAJOR))
        assertEquals(ScaleFamily.MODES, ScaleFamilies.of(Scales.IONIAN))
        assertEquals(ScaleFamily.BEBOP_SYMMETRIC, ScaleFamilies.of(Scales.CHROMATIC))
        assertEquals(ScaleFamily.ALTERED_DERIVED, ScaleFamilies.of(Scales.ALTERED))
        assertEquals(ScaleFamily.EXOTIC, ScaleFamilies.of(Scales.PHRYGIAN_DOMINANT))
    }
}
