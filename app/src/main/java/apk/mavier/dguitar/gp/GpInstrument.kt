package apk.mavier.dguitar.gp

import apk.mavier.dguitar.core.audio.Sf2SoundFont
import java.nio.charset.StandardCharsets

/**
 * A playable instrument preset from a SoundFont, addressed by the unique
 * `(bank, program)` pair assigned when the font is patched for playback.
 *
 * This type is alphaTab-free: the UI works exclusively with these values.
 */
data class GpInstrument(
    val id: String,
    val label: String,
    val fontKey: String,
    val bank: Int,
    val program: Int
)

/** A single font after melodic presets have been reassigned to a unique bank. */
data class GpPatchedFont(
    val key: String,
    val bank: Int,
    val bytes: ByteArray
)

/** A font key plus its raw bytes, before any patching. */
data class GpFontSource(
    val key: String,
    val bytes: ByteArray
)

/**
 * Builds the playback instrument catalog from raw SoundFont bytes. Every
 * melodic preset (bank != 128) of every font gets a unique bank so that
 * `(bank, program)` pairs never collide across fonts once alphaSynth merges
 * the loaded fonts into a single preset list.
 */
object GpSf2Catalog {

    const val PERCUSSION_BANK = 128

    fun build(fonts: List<GpFontSource>): List<GpPatchedFont> {
        val result = ArrayList<GpPatchedFont>(fonts.size)
        var nextBank = 1
        for (source in fonts) {
            val font = Sf2SoundFont.parse(source.bytes)
            val melodic = font.presets.filter { it.bank != PERCUSSION_BANK }
            if (melodic.isEmpty()) continue
            if (nextBank > MAX_BANK) break
            val bank = nextBank++
            val patched = patchMelodicBanks(source.bytes, bank)
            result.add(GpPatchedFont(source.key, bank, patched))
        }
        return result
    }

    /** Flattens the melodic presets of a font into instruments. */
    fun instrumentsOf(fontKey: String, raw: ByteArray, bank: Int): List<GpInstrument> {
        val font = Sf2SoundFont.parse(raw)
        return font.presets
            .filter { it.bank != PERCUSSION_BANK }
            .map { preset ->
                GpInstrument(
                    id = "$fontKey:${preset.program}",
                    label = preset.name,
                    fontKey = fontKey,
                    bank = bank,
                    program = preset.program
                )
            }
    }

    /**
     * Rewrites the `wBank` field of every melodic preset record in the `phdr`
     * chunk to [bank], leaving percussion presets and the terminal EOP record
     * untouched. Returns a copy; the input is not modified.
     */
    fun patchMelodicBanks(raw: ByteArray, bank: Int): ByteArray {
        val out = raw.copyOf()
        val phdr = locatePhdr(out) ?: return out
        var offset = phdr
        while (offset + 38 <= out.size) {
            val name = String(out, offset, 20, StandardCharsets.ISO_8859_1)
                .trimEnd('\u0000', ' ')
            if (name == "EOP") break
            val currentBank = u16(out, offset + 22)
            if (currentBank != PERCUSSION_BANK) {
                out[offset + 22] = (bank and 0xFF).toByte()
                out[offset + 23] = ((bank ushr 8) and 0xFF).toByte()
            }
            offset += 38
        }
        return out
    }

    private fun locatePhdr(bytes: ByteArray): Int? {
        var pos = 12
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, StandardCharsets.US_ASCII)
            val size = u32(bytes, pos + 4)
            if (size > Int.MAX_VALUE) return null
            val dataStart = pos + 8
            val dataEnd = dataStart + size.toInt()
            if (dataEnd > bytes.size) return null
            if (id == "LIST") {
                val listType = String(bytes, dataStart, 4, StandardCharsets.US_ASCII)
                if (listType == "pdta") {
                    var p = dataStart + 4
                    while (p + 8 <= dataEnd) {
                        val cid = String(bytes, p, 4, StandardCharsets.US_ASCII)
                        val csize = u32(bytes, p + 4)
                        if (csize > Int.MAX_VALUE) return null
                        if (cid == "phdr") return p + 8
                        p += 8 + csize.toInt() + (csize.toInt() and 1)
                    }
                    return null
                }
            }
            pos = dataEnd + (size.toInt() and 1)
        }
        return null
    }

    private fun u16(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)

    private fun u32(data: ByteArray, offset: Int): Long =
        (data[offset].toLong() and 0xFF) or
            ((data[offset + 1].toLong() and 0xFF) shl 8) or
            ((data[offset + 2].toLong() and 0xFF) shl 16) or
            ((data[offset + 3].toLong() and 0xFF) shl 24)

    private const val MAX_BANK = 2047
}
