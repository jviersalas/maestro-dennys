package apk.mavier.dguitar

import apk.mavier.dguitar.gp.GpBar
import apk.mavier.dguitar.gp.GpNote
import apk.mavier.dguitar.gp.GpTabNotationLayout
import apk.mavier.dguitar.gp.GpTechnique
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GpTabNotationLayoutTest {

    private val delta = 0.001f

    private fun bar(startMs: Long = 0L, endMs: Long = 1000L) = GpBar(
        index = 0,
        number = 1,
        startMs = startMs,
        endMs = endMs,
        timeSignatureNumerator = 4,
        timeSignatureDenominator = 4
    )

    private fun note(
        id: Long,
        startMs: Long,
        stringIndex: Int = 0,
        fret: Int = 0,
        endMs: Long = startMs + 100
    ) = GpNote(
        id = id,
        trackIndex = 0,
        barIndex = 0,
        beatIndex = 0,
        stringIndex = stringIndex,
        fret = fret,
        midi = 60 + fret,
        startMs = startMs,
        endMs = endMs,
        techniques = setOf(GpTechnique.NORMAL),
        technique = GpTechnique.NORMAL
    )

    @Test
    fun notesWithTheSameOnsetShareAColumn() {
        val columns = GpTabNotationLayout.columns(
            listOf(
                note(2, 500, stringIndex = 2, fret = 7),
                note(1, 0, stringIndex = 0, fret = 3),
                note(3, 500, stringIndex = 0, fret = 5)
            )
        )
        assertEquals(listOf(0L, 500L), columns.map { it.startMs })
        assertEquals(listOf(1L), columns[0].notes.map { it.id })
        assertEquals(listOf(3L, 2L), columns[1].notes.map { it.id })
    }

    @Test
    fun positionsFollowTimeInsideTheBar() {
        val xs = GpTabNotationLayout.xPositions(
            bar = bar(),
            startTimesMs = listOf(0L, 500L, 1000L),
            left = 0f,
            right = 100f,
            minGap = 10f
        )
        assertEquals(listOf(0f, 50f, 100f), xs)
    }

    @Test
    fun closeNotesArePushedApartToStayReadable() {
        val xs = GpTabNotationLayout.xPositions(
            bar = bar(),
            startTimesMs = listOf(0L, 10L, 20L),
            left = 0f,
            right = 100f,
            minGap = 10f
        )
        assertEquals(listOf(0f, 10f, 20f), xs)
    }

    @Test
    fun denseBarsCompressTheGapAndStayInsideTheirBounds() {
        val xs = GpTabNotationLayout.xPositions(
            bar = bar(),
            startTimesMs = listOf(0L, 100L, 200L, 300L, 400L, 500L),
            left = 0f,
            right = 100f,
            minGap = 30f
        )
        assertEquals(6, xs.size)
        assertEquals(0f, xs.first(), delta)
        assertEquals(100f, xs.last(), delta)
        for (index in 1 until xs.size) {
            assertTrue(xs[index] - xs[index - 1] >= 20f - delta)
        }
    }

    @Test
    fun notesNearTheEndAreShiftedBackTogether() {
        val xs = GpTabNotationLayout.xPositions(
            bar = bar(),
            startTimesMs = listOf(900L, 920L, 940L, 960L),
            left = 0f,
            right = 100f,
            minGap = 10f
        )
        assertEquals(listOf(70f, 80f, 90f, 100f), xs)
    }

    @Test
    fun singleNotesAndEmptyBarsAreHandled() {
        assertEquals(
            listOf(25f),
            GpTabNotationLayout.xPositions(bar(), listOf(250L), 0f, 100f, 10f)
        )
        assertEquals(
            emptyList<Float>(),
            GpTabNotationLayout.xPositions(bar(), emptyList(), 0f, 100f, 10f)
        )
    }
}
