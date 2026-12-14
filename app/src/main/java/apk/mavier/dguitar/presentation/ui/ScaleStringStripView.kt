package apk.mavier.dguitar.presentation.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import apk.mavier.dguitar.domain.model.Pitch
import apk.mavier.dguitar.domain.model.ScaleMode
import apk.mavier.dguitar.domain.model.Scales
import apk.mavier.dguitar.domain.model.SingleStringScale
import apk.mavier.dguitar.presentation.theme.NoteColorProvider
import kotlin.math.min

/**
 * Horizontal one-string scale strip: draws one octave from the lowest root on
 * the chosen string to the root one octave above, labelling each scale degree.
 * Purely visual; it does not handle touches.
 */
class ScaleStringStripView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var rootPc: Int = 0
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var scale: ScaleMode = Scales.default
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var openMidi: Int = 45
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var useFlats: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var colorsEnabled: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val density = resources.displayMetrics.density
    private fun dp(value: Float): Float = value * density

    private val boardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF6A4A3A.toInt() }
    private val boardEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
        color = 0xFF3A241C.toInt()
        alpha = 210
    }
    private val nutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE8DFC9.toInt() }
    private val stringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFD8D1C2.toInt()
        strokeCap = Paint.Cap.ROUND
        strokeWidth = dp(2.6f)
        alpha = 235
    }
    private val fretPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFC6B8A5.toInt()
        strokeWidth = dp(2f)
        alpha = 215
    }
    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val markerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        color = 0x40000000
    }
    private val rootRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.8f)
        color = 0xFFF7F2E7.toInt()
        alpha = 235
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val gutterFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gutterTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private val boardRect = RectF()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (h > 0) {
            boardPaint.shader = LinearGradient(
                0f,
                0f,
                0f,
                h.toFloat(),
                intArrayOf(0xFF6A4A3A.toInt(), 0xFF4E3328.toInt()),
                null,
                Shader.TileMode.CLAMP
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val gutterWidth = dp(36f)
        val boardStartX = gutterWidth + dp(4f)
        val boardRight = width.toFloat()
        val boardTop = dp(4f)
        val boardBottom = height - dp(4f)
        if (boardRight <= boardStartX) return

        val cellWidth = (boardRight - boardStartX) / SingleStringScale.CELL_COUNT
        val centerY = (boardTop + boardBottom) / 2f
        val noteRadius = min(
            cellWidth * 0.42f,
            (boardBottom - boardTop) * 0.38f
        )

        boardRect.set(boardStartX, boardTop, boardRight, boardBottom)
        canvas.drawRoundRect(boardRect, dp(10f), dp(10f), boardPaint)
        canvas.drawRoundRect(boardRect, dp(10f), dp(10f), boardEdgePaint)

        for (fret in 1 until SingleStringScale.CELL_COUNT) {
            val x = boardStartX + fret * cellWidth
            canvas.drawLine(
                x,
                boardTop + dp(6f),
                x,
                boardBottom - dp(6f),
                fretPaint
            )
        }

        canvas.drawRect(
            boardStartX - dp(4f),
            boardTop,
            boardStartX,
            boardBottom,
            nutPaint
        )
        canvas.drawLine(boardStartX, centerY, boardRight, centerY, stringPaint)

        drawOpenString(canvas, gutterWidth, centerY, noteRadius)

        val positions = SingleStringScale.positions(rootPc, scale, openMidi)
        for (position in positions) {
            val cx = boardStartX + (position.cellIndex + 0.5f) * cellWidth
            val pitchClass = Pitch.pitchClass(openMidi + position.fret)
            val fill = if (colorsEnabled) {
                NoteColorProvider.noteColor(pitchClass)
            } else {
                NoteColorProvider.NEUTRAL_FILL
            }
            markerPaint.color = fill
            markerPaint.alpha = 255
            canvas.drawCircle(cx, centerY, noteRadius, markerPaint)
            canvas.drawCircle(cx, centerY, noteRadius, markerBorderPaint)
            if (position.isRoot) {
                canvas.drawCircle(cx, centerY, noteRadius + dp(2.5f), rootRingPaint)
            }
            drawLabel(
                canvas,
                position.label,
                cx,
                centerY,
                noteRadius,
                NoteColorProvider.textColorFor(fill)
            )
        }
    }

    private fun drawOpenString(canvas: Canvas, gutterWidth: Float, centerY: Float, noteRadius: Float) {
        val cx = gutterWidth * 0.5f
        val radius = min(noteRadius, dp(12f))
        val openPitchClass = Pitch.pitchClass(openMidi)
        val degree = scale.degreeOf(rootPc, openPitchClass)
        val colored = degree > 0 && colorsEnabled
        val fill = if (colored) {
            NoteColorProvider.noteColor(openPitchClass)
        } else {
            0xFF1B1825.toInt()
        }
        gutterFillPaint.color = fill
        gutterFillPaint.alpha = 255
        canvas.drawCircle(cx, centerY, radius, gutterFillPaint)
        canvas.drawCircle(cx, centerY, radius, markerBorderPaint)

        val textColor = if (colored) {
            NoteColorProvider.textColorFor(fill)
        } else {
            0xFFB9B3C9.toInt()
        }
        gutterTextPaint.color = textColor
        gutterTextPaint.textSize = radius * 0.86f
        val baseline = centerY - (gutterTextPaint.ascent() + gutterTextPaint.descent()) / 2f
        canvas.drawText(Pitch.name(openPitchClass, useFlats), cx, baseline, gutterTextPaint)
    }

    private fun drawLabel(
        canvas: Canvas,
        label: String,
        cx: Float,
        cy: Float,
        radius: Float,
        color: Int
    ) {
        labelPaint.color = color
        var textSize = radius * 1.05f
        labelPaint.textSize = textSize
        val maxWidth = radius * 1.55f
        val measured = labelPaint.measureText(label)
        if (measured > maxWidth && measured > 0f) {
            textSize *= maxWidth / measured
            labelPaint.textSize = textSize
        }
        val baseline = cy - (labelPaint.ascent() + labelPaint.descent()) / 2f
        canvas.drawText(label, cx, baseline, labelPaint)
    }
}
