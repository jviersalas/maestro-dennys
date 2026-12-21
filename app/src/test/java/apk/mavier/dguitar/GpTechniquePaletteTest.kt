package apk.mavier.dguitar

import apk.mavier.dguitar.gp.GpTechnique
import apk.mavier.dguitar.presentation.gp.GpTechniquePalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GpTechniquePaletteTest {

    @Test
    fun everyTechniqueHasItsOwnColor() {
        val colors = GpTechnique.entries.map { GpTechniquePalette.color(it) }
        assertEquals(GpTechnique.entries.size, colors.toSet().size)
    }

    @Test
    fun labelsAndGlyphsAreInformative() {
        for (technique in GpTechnique.entries) {
            assertTrue(technique.label.isNotBlank())
        }
        assertTrue(GpTechniquePalette.glyph(GpTechnique.NORMAL).isEmpty())
        for (technique in GpTechnique.entries - GpTechnique.NORMAL) {
            assertTrue(GpTechniquePalette.glyph(technique).isNotBlank())
        }
    }

    @Test
    fun textColorContrastsWithFill() {
        val darkText = GpTechniquePalette.textColorFor(0xFFFFFFFF.toInt())
        val lightText = GpTechniquePalette.textColorFor(0xFF101010.toInt())
        assertNotEquals(darkText, lightText)
        assertEquals(0xFF0E0E14.toInt(), darkText)
        assertEquals(0xFFFFFFFF.toInt(), lightText)
    }
}
