package apk.mavier.dguitar.presentation.guide.android

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import apk.mavier.dguitar.presentation.guide.PulseHost
import apk.mavier.dguitar.presentation.guide.PulseRenderModel

/** Adds the pulsing halo layer to the window root without intercepting touches. */
internal class AndroidPulseHost(
    private val surface: ViewGroup,
    context: Context,
) : PulseHost {

    private val halo = PulseHaloView(context)
    private var attached = false
    private var currentModel: PulseRenderModel? = null
    private var animator: ObjectAnimator? = null
    private val layoutListener =
        View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            currentModel?.let { applyModel(it) }
        }

    init {
        halo.visibility = View.GONE
        halo.addOnLayoutChangeListener(layoutListener)
    }

    private fun attach() {
        if (attached) return
        surface.addView(
            halo,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        attached = true
    }

    fun detach() {
        currentModel = null
        stopAnimator()
        halo.animate().cancel()
        halo.removeOnLayoutChangeListener(layoutListener)
        (halo.parent as? ViewGroup)?.removeView(halo)
        attached = false
    }

    override fun animationsEnabled(): Boolean = areSystemAnimationsEnabled()

    override fun show(model: PulseRenderModel) {
        if (!attached) attach()
        currentModel = model
        halo.animate().cancel()
        if (halo.visibility != View.VISIBLE) {
            halo.alpha = if (model.animate) 1f else 0.9f
            halo.visibility = View.VISIBLE
            halo.post { if (currentModel === model) applyModel(model) }
        }
        applyModel(model)
        if (model.animate) startAnimator() else {
            stopAnimator()
            halo.alpha = 0.9f
        }
    }

    private fun applyModel(model: PulseRenderModel) {
        val location = IntArray(2)
        halo.getLocationInWindow(location)
        val pad = model.target.paddingPx
        val raw = model.target.bounds
        halo.setBounds(
            RectF(
                raw.left - pad - location[0],
                raw.top - pad - location[1],
                raw.right + pad - location[0],
                raw.bottom + pad - location[1]
            )
        )
    }

    private fun startAnimator() {
        val existing = animator
        if (existing != null) {
            if (!existing.isStarted) existing.start()
            return
        }
        animator = ObjectAnimator.ofFloat(halo, View.ALPHA, 1f, 0.3f).apply {
            duration = 750L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
    }

    private fun stopAnimator() {
        animator?.cancel()
        animator = null
    }

    override fun hide() {
        currentModel = null
        stopAnimator()
        halo.animate().cancel()
        halo.alpha = 1f
        halo.visibility = View.GONE
    }

    override fun postAfterLayout(action: () -> Unit) {
        surface.postAfterNextLayout(action)
    }
}
