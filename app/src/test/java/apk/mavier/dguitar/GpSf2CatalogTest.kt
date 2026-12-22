package apk.mavier.dguitar

import apk.mavier.dguitar.core.audio.Sf2SoundFont
import apk.mavier.dguitar.gp.GpFontSource
import apk.mavier.dguitar.gp.GpSf2Catalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GpSf2CatalogTest {

    @Test
    fun patchMelodicBanksReassignsOnlyMelodicPresets() {
        val bytes = sf2("guitar_acoustic.sf2")
        val original = Sf2SoundFont.parse(bytes)
        val originalPrograms = original.presets.map { it.program }

        val patched = GpSf2Catalog.patchMelodicBanks(bytes, 7)
        val reparsed = Sf2SoundFont.parse(patched)

        assertEquals(original.presets.size, reparsed.presets.size)
        for (i in reparsed.presets.indices) {
            assertEquals(originalPrograms[i], reparsed.presets[i].program)
            assertEquals("preset ${reparsed.presets[i].name}", 7, reparsed.presets[i].bank)
        }
    }

    @Test
    fun patchLeavesPercussionPresetsUntouched() {
        val bytes = sf2("tama_rock_star.sf2")
        val patched = GpSf2Catalog.patchMelodicBanks(bytes, 3)
        val reparsed = Sf2SoundFont.parse(patched)
        assertTrue(reparsed.hasPercussion())
        val percussion = reparsed.percussionPreset()
        assertNotNull(percussion)
        assertEquals(128, percussion!!.bank)
    }

    @Test
    fun buildAssignsUniqueBanksAcrossFonts() {
        val fonts = listOf(
            GpFontSource("sf2/guitar_acoustic.sf2", sf2("guitar_acoustic.sf2")),
            GpFontSource("sf2/bass_yr.sf2", sf2("bass_yr.sf2"))
        )
        val patched = GpSf2Catalog.build(fonts)

        assertEquals(2, patched.size)
        assertEquals(1, patched[0].bank)
        assertEquals(2, patched[1].bank)

        val guitar = Sf2SoundFont.parse(patched[0].bytes)
        val bass = Sf2SoundFont.parse(patched[1].bytes)
        assertTrue(guitar.presets.all { it.bank == 1 })
        assertTrue(bass.presets.all { it.bank == 2 })
    }

    @Test
    fun instrumentsOfListsOnlyMelodicPresets() {
        val bytes = sf2("guitar_acoustic.sf2")
        val instruments = GpSf2Catalog.instrumentsOf("sf2/guitar_acoustic.sf2", bytes, 5)
        assertEquals(9, instruments.size)
        assertEquals("Acoustic Guitar", instruments.first().label)
        assertTrue(instruments.all { it.bank == 5 })
        assertTrue(instruments.map { it.program } == (0..8).toList())
    }

    private fun sf2(name: String): ByteArray {
        val file = listOf(
            "src/main/assets/sf2/$name",
            "app/src/main/assets/sf2/$name"
        ).map(::File).firstOrNull { it.isFile }
        assertTrue("Missing asset $name", file != null)
        return file!!.readBytes()
    }
}
