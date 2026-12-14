package apk.mavier.dguitar.presentation.guide.android

import android.content.Intent
import android.os.Bundle
import android.view.View
import apk.mavier.dguitar.presentation.guide.GuideId
import apk.mavier.dguitar.presentation.guide.GuideLaunchSource
import apk.mavier.dguitar.presentation.guide.GuideRect
import apk.mavier.dguitar.presentation.guide.GuideRequest
import apk.mavier.dguitar.presentation.guide.GuideSnapshot
import apk.mavier.dguitar.presentation.guide.HighlightShape
import apk.mavier.dguitar.presentation.guide.ResolvedTarget
import apk.mavier.dguitar.presentation.guide.StepId
import apk.mavier.dguitar.presentation.guide.TargetLookup
import apk.mavier.dguitar.presentation.guide.TargetResolver

/**
 * Resolves a view lazily. Bounds are returned in window coordinates; the host
 * translates them into its own surface coordinates when drawing.
 */
fun View.asGuideTarget(
    shape: HighlightShape = HighlightShape.Rounded,
    paddingDp: Float = 8f,
): TargetLookup {
    if (!isAttachedToWindow) return TargetLookup.Pending
    if (!isShown) return TargetLookup.Missing
    if (width <= 0 || height <= 0) return TargetLookup.Pending
    val location = IntArray(2)
    getLocationInWindow(location)
    val left = location[0].toFloat()
    val top = location[1].toFloat()
    return TargetLookup.Ready(
        ResolvedTarget(
            bounds = GuideRect(left, top, left + width, top + height),
            shape = shape,
            paddingPx = paddingDp * resources.displayMetrics.density,
        )
    )
}

fun View.asTargetResolver(
    shape: HighlightShape = HighlightShape.Rounded,
    paddingDp: Float = 8f,
): TargetResolver = TargetResolver { asGuideTarget(shape, paddingDp) }

/** Lazy resolver: [provider] is evaluated again on every resolution. */
fun viewTarget(
    provider: () -> View?,
    shape: HighlightShape = HighlightShape.Rounded,
    paddingDp: Float = 8f,
): TargetResolver = TargetResolver {
    provider()?.asGuideTarget(shape, paddingDp) ?: TargetLookup.Missing
}

private const val KEY_SNAPSHOT_GUIDE_ID = "guide_snapshot_id"
private const val KEY_SNAPSHOT_STEP_ID = "guide_snapshot_step_id"
private const val KEY_SNAPSHOT_STEP_INDEX = "guide_snapshot_step_index"
private const val KEY_SNAPSHOT_SOURCE = "guide_snapshot_source"

fun Bundle.putGuideSnapshot(snapshot: GuideSnapshot?) {
    if (snapshot == null) {
        remove(KEY_SNAPSHOT_GUIDE_ID)
        remove(KEY_SNAPSHOT_STEP_ID)
        remove(KEY_SNAPSHOT_STEP_INDEX)
        remove(KEY_SNAPSHOT_SOURCE)
        return
    }
    putString(KEY_SNAPSHOT_GUIDE_ID, snapshot.guideId.value)
    putString(KEY_SNAPSHOT_STEP_ID, snapshot.stepId.value)
    putInt(KEY_SNAPSHOT_STEP_INDEX, snapshot.stepIndex)
    putString(KEY_SNAPSHOT_SOURCE, snapshot.source.name)
}

fun Bundle.guideSnapshot(): GuideSnapshot? {
    val guideId = getString(KEY_SNAPSHOT_GUIDE_ID) ?: return null
    val stepId = getString(KEY_SNAPSHOT_STEP_ID) ?: return null
    val source = getString(KEY_SNAPSHOT_SOURCE)
        ?.let { name -> runCatching { GuideLaunchSource.valueOf(name) }.getOrNull() }
        ?: GuideLaunchSource.FirstRun
    return GuideSnapshot(
        guideId = GuideId(guideId),
        stepId = StepId(stepId),
        stepIndex = getInt(KEY_SNAPSHOT_STEP_INDEX, 0),
        source = source,
    )
}

private const val KEY_REQUEST_GUIDE_ID = "guide_request_id"
private const val KEY_REQUEST_SOURCE = "guide_request_source"

fun Intent.putGuideRequest(request: GuideRequest): Intent = apply {
    putExtra(KEY_REQUEST_GUIDE_ID, request.guideId.value)
    putExtra(KEY_REQUEST_SOURCE, request.source.name)
}

fun Intent.guideRequest(): GuideRequest? {
    val guideId = getStringExtra(KEY_REQUEST_GUIDE_ID) ?: return null
    val source = getStringExtra(KEY_REQUEST_SOURCE)
        ?.let { name -> runCatching { GuideLaunchSource.valueOf(name) }.getOrNull() }
        ?: GuideLaunchSource.Settings
    return GuideRequest(GuideId(guideId), source)
}

/** Reads and removes the replay request so it is only handled once. */
fun Intent.takeGuideRequest(): GuideRequest? {
    val request = guideRequest() ?: return null
    removeExtra(KEY_REQUEST_GUIDE_ID)
    removeExtra(KEY_REQUEST_SOURCE)
    return request
}
