package apk.mavier.dguitar

import apk.mavier.dguitar.data.format.StrumPatternCodec
import apk.mavier.dguitar.domain.model.StrumDirection
import apk.mavier.dguitar.domain.model.StrumPattern
import apk.mavier.dguitar.domain.model.StrumPatterns
import apk.mavier.dguitar.domain.model.StrumStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StrumPatternCodecTest {

    private fun custom(
        id: String = "custom-1",
        strokes: List<StrumStroke> = listOf(
            StrumStroke(0, StrumDirection.DOWN, accent = true),
            StrumStroke(2, StrumDirection.DOWN),
            StrumStroke(3, StrumDirection.UP)
        )
    ) = StrumPattern(
        id = id,
        name = "Mi rasgueo",
        beatsPerBar = 4,
        subdivisionsPerBeat = 2,
        strokes = strokes
    )

    @Test
    fun roundTripKeepsCustomPatterns() {
        val decoded = StrumPatternCodec.decode(
            StrumPatternCodec.encode(listOf(custom()))
        )

        assertEquals(1, decoded.size)
        val pattern = decoded.single()
        assertEquals("custom-1", pattern.id)
        assertEquals("Mi rasgueo", pattern.name)
        assertEquals(4, pattern.beatsPerBar)
        assertEquals(2, pattern.subdivisionsPerBeat)
        assertEquals(
            listOf(0, 2, 3),
            pattern.strokes.map { it.step }
        )
        assertEquals(StrumDirection.UP, pattern.strokes.last().direction)
        assertTrue(pattern.strokes.first().accent)
    }

    @Test
    fun builtInPatternsAreNotPersisted() {
        val decoded = StrumPatternCodec.decode(
            StrumPatternCodec.encode(listOf(StrumPatterns.popBasic))
        )

        assertTrue(decoded.isEmpty())
    }

    @Test
    fun invalidPatternsAreSkipped() {
        val valid = StrumPatternCodec.encode(listOf(custom(id = "custom-ok")))
        val invalid = """
            {
              "id": "custom-bad",
              "name": "Malo",
              "beats": 4,
              "subdivisions": 2,
              "strokes": [{"step": 9, "dir": "DOWN", "accent": false}]
            }
        """.trimIndent()
        val raw = "[" + invalid + "," + valid.removePrefix("[").removeSuffix("]") + "]"

        val decoded = StrumPatternCodec.decode(raw)

        assertEquals(listOf("custom-ok"), decoded.map { it.id })
    }

    @Test
    fun nullOrBrokenInputReturnsNoPatterns() {
        assertTrue(StrumPatternCodec.decode(null).isEmpty())
        assertTrue(StrumPatternCodec.decode("").isEmpty())
        assertTrue(StrumPatternCodec.decode("no es json").isEmpty())
    }
}
