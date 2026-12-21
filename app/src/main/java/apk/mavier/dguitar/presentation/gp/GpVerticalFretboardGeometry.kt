package apk.mavier.dguitar.presentation.gp

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Vertical fretboard measurements: strings run vertically with the lowest
 * (thickest) string on the left, frets are horizontal wires and fret numbers
 * live in the right-hand gutter. Zoom and scroll are intentionally passed to
 * the helpers so the geometry stays pure and testable.
 */
class GpVerticalFretboardGeometry private constructor(
    val width: Float,
    val height: Float,
    val boardLeft: Float,
    val boardRight: Float,
    val gutterRight: Float,
    val stringXs: FloatArray,
    val topLaneHeight: Float,
    val baseFretHeight: Float,
    val baseNoteRadius: Float,
    val bottomPadding: Float,
    val fretCount: Int
) {

    val boardCenterX: Float
        get() = (boardLeft + boardRight) * 0.5f

    fun fretHeight(zoom: Float): Float = baseFretHeight * zoom

    fun nutY(scrollY: Float): Float = topLaneHeight - scrollY

    fun wireY(fret: Int, scrollY: Float, zoom: Float): Float =
        nutY(scrollY) + fret * fretHeight(zoom)

    fun cellCenterY(fret: Int, scrollY: Float, zoom: Float): Float =
        if (fret <= 0) {
            nutY(scrollY) - topLaneHeight * 0.45f
        } else {
            nutY(scrollY) + (fret - 0.5f) * fretHeight(zoom)
        }

    fun maxScroll(zoom: Float): Float = max(
        0f,
        topLaneHeight + fretCount * fretHeight(zoom) + bottomPadding - height
    )

    fun clampScroll(value: Float, zoom: Float): Float =
        value.coerceIn(0f, maxScroll(zoom))

    fun noteRadius(zoom: Float): Float =
        baseNoteRadius * sqrt(zoom).coerceIn(0.86f, 1.35f)

    fun stringThickness(index: Int, density: Float): Float {
        val count = stringXs.size
        if (count <= 1) return 3.5f * density
        return (1.8f + 4.2f * index / (count - 1)) * density
    }

    companion object {

        private fun dp(value: Float, density: Float): Float = value * density

        fun compute(
            width: Int,
            height: Int,
            stringCount: Int,
            density: Float,
            fretCount: Int
        ): GpVerticalFretboardGeometry? {
            if (width <= 0 || height <= 0) return null
            val count = stringCount.coerceAtLeast(1)
            val marginLeft = dp(14f, density)
            val gutter = dp(30f, density)
            val boardLeft = marginLeft
            val boardRight = max(boardLeft + dp(60f, density), width - gutter)
            val innerPadding = min(dp(14f, density), (boardRight - boardLeft) * 0.12f)
            val startX = boardLeft + innerPadding
            val endX = boardRight - innerPadding

            val stringXs = FloatArray(count)
            if (count == 1) {
                stringXs[0] = (boardLeft + boardRight) * 0.5f
            } else {
                for (index in 0 until count) {
                    stringXs[index] = endX - (endX - startX) * index / (count - 1)
                }
            }

            val topLane = dp(34f, density)
            val baseFretHeight = (height / 7.4f).coerceIn(
                dp(50f, density),
                dp(76f, density)
            )
            val stringGap = if (count > 1) abs(stringXs[1] - stringXs[0]) else dp(80f, density)
            val baseNoteRadius = min(
                stringGap * 0.40f,
                baseFretHeight * 0.30f
            ).coerceIn(dp(10f, density), dp(18f, density))

            return GpVerticalFretboardGeometry(
                width = width.toFloat(),
                height = height.toFloat(),
                boardLeft = boardLeft,
                boardRight = boardRight,
                gutterRight = gutter,
                stringXs = stringXs,
                topLaneHeight = topLane,
                baseFretHeight = baseFretHeight,
                baseNoteRadius = baseNoteRadius,
                bottomPadding = dp(10f, density),
                fretCount = fretCount
            )
        }
    }
}
