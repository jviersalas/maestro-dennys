package apk.mavier.dguitar.presentation.guide.android

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import androidx.core.content.ContextCompat
import apk.mavier.dguitar.R

/** Non-interactive halo drawn around the first module card as an idle invitation. */
internal class PulseHaloView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private val accent = ContextCompat.getColor(context, R.color.accent)
    private val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 7f * density
        color = Color.argb(55, Color.red(accent), Color.green(accent), Color.blue(accent))
    }
    private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        color = accent
    }
    private val rect = RectF()
    private var hasBounds = false
    private val radius = 18f * density

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setBounds(bounds: RectF) {
        rect.set(bounds)
        hasBounds = true
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (!hasBounds || rect.isEmpty) return
        canvas.drawRoundRect(rect, radius, radius, outerPaint)
        canvas.drawRoundRect(rect, radius, radius, innerPaint)
    }
}
