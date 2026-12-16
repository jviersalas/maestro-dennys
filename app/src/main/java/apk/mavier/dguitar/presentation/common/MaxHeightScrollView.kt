package apk.mavier.dguitar.presentation.common

import android.content.Context
import android.util.AttributeSet
import android.widget.ScrollView

/**
 * ScrollView whose measured height never exceeds a share of the screen. In a
 * dialog, a plain wrap_content ScrollView can grow past the window and clip its
 * content without scrolling; capping the height keeps the overflow scrollable.
 */
class MaxHeightScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : ScrollView(context, attrs, defStyleAttr) {

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val maxHeight = (resources.displayMetrics.heightPixels * MAX_SCREEN_FRACTION).toInt()
        val cappedSpec = MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST)
        super.onMeasure(widthMeasureSpec, cappedSpec)
    }

    private companion object {
        const val MAX_SCREEN_FRACTION = 0.78f
    }
}
