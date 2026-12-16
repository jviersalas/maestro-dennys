package apk.mavier.dguitar.presentation.guide.android

import android.content.Context
import android.graphics.RectF
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.TextView
import apk.mavier.dguitar.R
import apk.mavier.dguitar.presentation.guide.BubblePlacement
import apk.mavier.dguitar.presentation.guide.GuideHost
import apk.mavier.dguitar.presentation.guide.GuideRenderModel
import apk.mavier.dguitar.presentation.guide.GuideState
import kotlin.math.min
import kotlin.math.roundToInt

internal fun areSystemAnimationsEnabled(): Boolean =
    runCatching { android.animation.ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)

/**
 * Schedules [action] after the view is attached and after the next layout pass.
 * It is safe to call while the window is still being created (for example in onCreate).
 */
internal fun View.postAfterNextLayout(action: () -> Unit) {
    if (!isAttachedToWindow) {
        addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.removeOnAttachStateChangeListener(this)
                v.postAfterNextLayout(action)
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        })
        return
    }
    val observer = viewTreeObserver
    if (!observer.isAlive) {
        post(action)
        return
    }
    val listener = object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            if (viewTreeObserver.isAlive) {
                viewTreeObserver.removeOnPreDrawListener(this)
            }
            post(action)
            return true
        }
    }
    observer.addOnPreDrawListener(listener)
}

/**
 * Adds the scrim + bubble layer to the window root and keeps it anchored to the
 * target rectangle reported by the controller.
 */
internal class AndroidGuideHost(
    private val surface: ViewGroup,
    context: Context,
) : GuideHost {

    var onNext: () -> Unit = {}
    var onSkip: () -> Unit = {}

    private val density = context.resources.displayMetrics.density
    private val overlay = FrameLayout(context)
    private val scrim = GuideScrimView(context)
    private val bubble: View =
        LayoutInflater.from(context).inflate(R.layout.view_guide_bubble, overlay, false)
    private val titleView = bubble.findViewById<TextView>(R.id.guideTitle)
    private val counterView = bubble.findViewById<TextView>(R.id.guideCounter)
    private val bodyView = bubble.findViewById<TextView>(R.id.guideBody)
    private val skipButton = bubble.findViewById<TextView>(R.id.guideSkip)
    private val nextButton = bubble.findViewById<TextView>(R.id.guideNext)

    private var attached = false
    private var currentModel: GuideRenderModel? = null
    private val layoutListener =
        View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (currentModel != null) applyModel()
        }

    init {
        overlay.visibility = View.GONE
        overlay.clipChildren = false
        overlay.clipToPadding = false
        overlay.addView(
            scrim,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        overlay.addView(
            bubble,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        scrim.setOnTouchListener { _, _ -> true }
        bubble.isClickable = true
        nextButton.setOnClickListener { onNext() }
        skipButton.setOnClickListener { onSkip() }
        overlay.addOnLayoutChangeListener(layoutListener)
    }

    private fun attach() {
        if (attached) return
        surface.addView(
            overlay,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        attached = true
    }

    fun detach() {
        currentModel = null
        overlay.animate().cancel()
        overlay.removeOnLayoutChangeListener(layoutListener)
        (overlay.parent as? ViewGroup)?.removeView(overlay)
        attached = false
    }

    override fun animationsEnabled(): Boolean = areSystemAnimationsEnabled()

    override fun render(model: GuideRenderModel) {
        if (!attached) attach()
        currentModel = model
        titleView.text = model.title
        bodyView.text = model.body
        counterView.text =
            surface.context.getString(R.string.guide_step_counter, model.stepNumber, model.stepCount)
        nextButton.text =
            surface.context.getString(if (model.isLast) R.string.guide_done else R.string.guide_next)
        skipButton.visibility = if (model.isLast) View.GONE else View.VISIBLE
        bubble.contentDescription = "${model.title}. ${model.body}"
        applyModel()
        overlay.animate().cancel()
        if (overlay.visibility != View.VISIBLE) {
            if (model.animate) {
                overlay.alpha = 0f
                overlay.visibility = View.VISIBLE
                overlay.animate().alpha(1f).setDuration(180L).start()
            } else {
                overlay.alpha = 1f
                overlay.visibility = View.VISIBLE
            }
            overlay.post { if (currentModel === model) applyModel() }
        } else {
            if (overlay.alpha < 1f && !model.animate) overlay.alpha = 1f
        }
    }

    private fun applyModel() {
        val model = currentModel ?: return
        if (overlay.width <= 0 || overlay.height <= 0) return
        val overlayLocation = IntArray(2)
        overlay.getLocationInWindow(overlayLocation)
        val pad = model.target.paddingPx
        val raw = model.target.bounds
        val targetRect = RectF(
            raw.left - pad - overlayLocation[0],
            raw.top - pad - overlayLocation[1],
            raw.right + pad - overlayLocation[0],
            raw.bottom + pad - overlayLocation[1]
        )
        scrim.updateHole(targetRect, model.target.shape)
        positionBubble(targetRect, model.placement)
    }

    private fun positionBubble(target: RectF, placement: BubblePlacement) {
        val overlayWidth = overlay.width
        val overlayHeight = overlay.height
        val margin = min(dp(16), (overlayWidth / 10).coerceAtLeast(1))
        val gap = dp(12)
        val maxWidth = min(overlayWidth - margin * 2, dp(340)).coerceAtLeast(dp(180).coerceAtMost(overlayWidth - margin * 2))
        val widthSpec = View.MeasureSpec.makeMeasureSpec(maxWidth.coerceAtLeast(1), View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        bubble.measure(widthSpec, heightSpec)
        val bubbleWidth = bubble.measuredWidth
        val bubbleHeight = bubble.measuredHeight

        var left = target.centerX() - bubbleWidth / 2f
        val maxLeft = (overlayWidth - margin - bubbleWidth).toFloat()
        left = left.coerceIn(margin.toFloat(), maxLeft.coerceAtLeast(margin.toFloat()))

        val spaceBelow = overlayHeight - target.bottom - gap - margin
        val spaceAbove = target.top - gap - margin
        val preferBelow = when (placement) {
            BubblePlacement.Below -> true
            BubblePlacement.Above -> false
            BubblePlacement.Auto,
            BubblePlacement.Center,
            BubblePlacement.Start,
            BubblePlacement.End -> spaceBelow >= bubbleHeight || spaceBelow >= spaceAbove
        }
        val fitsBelow = spaceBelow >= bubbleHeight
        val fitsAbove = spaceAbove >= bubbleHeight
        val below = when {
            preferBelow && (fitsBelow || !fitsAbove) -> true
            !preferBelow && (fitsAbove || !fitsBelow) -> false
            fitsBelow -> true
            fitsAbove -> false
            else -> spaceBelow >= spaceAbove
        }
        var top = if (below) target.bottom + gap else target.top - gap - bubbleHeight
        if (top + bubbleHeight > overlayHeight - margin) {
            top = (overlayHeight - margin - bubbleHeight).toFloat()
        }
        if (top < margin) top = margin.toFloat()

        val params = bubble.layoutParams as FrameLayout.LayoutParams
        params.width = bubbleWidth
        params.height = bubbleHeight
        params.leftMargin = left.roundToInt()
        params.topMargin = top.roundToInt()
        bubble.layoutParams = params
    }

    override fun clear(animated: Boolean) {
        currentModel = null
        if (!attached) return
        overlay.animate().cancel()
        if (animated && overlay.visibility == View.VISIBLE) {
            overlay.animate()
                .alpha(0f)
                .setDuration(120L)
                .withEndAction {
                    if (currentModel == null) overlay.visibility = View.GONE
                }
                .start()
        } else {
            overlay.alpha = 1f
            overlay.visibility = View.GONE
        }
    }

    override fun postAfterLayout(action: () -> Unit) {
        surface.postAfterNextLayout(action)
    }

    private fun dp(value: Int): Int = (value * density).roundToInt()
}
