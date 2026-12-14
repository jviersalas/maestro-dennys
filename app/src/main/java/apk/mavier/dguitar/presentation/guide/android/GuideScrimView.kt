package apk.mavier.dguitar.presentation.guide.android

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import apk.mavier.dguitar.R
import apk.mavier.dguitar.presentation.guide.HighlightShape

/** Draws the dark scrim with a transparent rounded hole and an accent ring. */
internal class GuideScrimView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private val scrimPaint = Paint().apply {
        color = Color.argb(184, 0, 0, 0)
        style = Paint.Style.FILL
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.accent)
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
    }
    private val holePath = Path()
    private var holeRect: RectF? = null
    private var shape: HighlightShape = HighlightShape.Rounded
    private val defaultRadius = 16f * density

    init {
        isClickable = true
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun updateHole(rect: RectF, shape: HighlightShape) {
        this.holeRect = RectF(rect)
        this.shape = shape
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent?): Boolean = true

    override fun onDraw(canvas: Canvas) {
        val rect = holeRect
        val widthF = width.toFloat()
        val heightF = height.toFloat()
        if (rect == null || rect.isEmpty) {
            canvas.drawRect(0f, 0f, widthF, heightF, scrimPaint)
            return
        }
        holePath.reset()
        when (val current = shape) {
            HighlightShape.Circle -> holePath.addOval(rect, Path.Direction.CW)
            is HighlightShape.RoundedRect -> holePath.addRoundRect(
                rect,
                current.cornerRadiusPx,
                current.cornerRadiusPx,
                Path.Direction.CW
            )

            HighlightShape.Rounded -> holePath.addRoundRect(
                rect,
                defaultRadius,
                defaultRadius,
                Path.Direction.CW
            )
        }
        val checkpoint = canvas.save()
        canvas.clipOutPath(holePath)
        canvas.drawRect(0f, 0f, widthF, heightF, scrimPaint)
        canvas.restoreToCount(checkpoint)
        canvas.drawPath(holePath, ringPaint)
    }
}
