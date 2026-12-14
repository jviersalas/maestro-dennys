package apk.mavier.dguitar.presentation.guide

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Pure state machine for guided tours. It knows nothing about Android views:
 * targets are resolved through [TargetResolver] and drawing happens through [GuideHost].
 */
class GuideController(
    catalog: GuideCatalog,
    private val host: GuideHost,
    private val progress: GuideProgressStore,
) {
    private var catalog: GuideCatalog = catalog

    private val _state = MutableStateFlow<GuideState>(GuideState.Idle)
    val state: StateFlow<GuideState> = _state

    private var activeGuide: GuideDefinition? = null
    private var activeStepIndex = 0
    private var activeSource = GuideLaunchSource.Manual
    private var activeOnEnd: ((GuideEndReason) -> Unit)? = null
    private var activeEndReason: GuideEndReason = GuideEndReason.NoStepsAvailable
    private val stateListeners = mutableListOf<(GuideState) -> Unit>()

    /** Affects later [start] calls; a running session keeps its frozen definition. */
    fun replaceCatalog(catalog: GuideCatalog) {
        this.catalog = catalog
    }

    internal fun addStateListener(listener: (GuideState) -> Unit): () -> Unit {
        stateListeners += listener
        return { stateListeners -= listener }
    }

    /**
     * Returns false if the guide does not exist or if [policy] is OnlyIfUnseen and it was
     * already seen. A running session is superseded when another one starts.
     */
    fun start(
        guideId: GuideId,
        source: GuideLaunchSource = GuideLaunchSource.Manual,
        policy: GuideLaunchPolicy = GuideLaunchPolicy.Always,
        onEnd: (GuideEndReason) -> Unit = {},
    ): Boolean {
        if (policy == GuideLaunchPolicy.OnlyIfUnseen && progress.isSeen(guideId)) return false
        val definition = catalog.get(guideId) ?: return false
        if (activeGuide != null) finish(GuideEndReason.Superseded)
        activeGuide = definition
        activeSource = source
        activeStepIndex = 0
        activeOnEnd = onEnd
        if (definition.steps.isEmpty()) {
            finish(GuideEndReason.NoStepsAvailable)
            return true
        }
        seekAndRender(0, GuideEndReason.NoStepsAvailable)
        return true
    }

    fun next() {
        val guide = activeGuide ?: return
        if (_state.value !is GuideState.Running) return
        if (!hasEligibleAfter(guide, activeStepIndex)) {
            finish(GuideEndReason.Completed)
            return
        }
        seekAndRender(activeStepIndex + 1, GuideEndReason.Completed)
    }

    fun skip() {
        if (activeGuide != null) finish(GuideEndReason.Skipped)
    }

    fun handleBack(): Boolean {
        if (activeGuide == null) return false
        finish(GuideEndReason.CancelledByBack)
        return true
    }

    fun pause() {
        val guide = activeGuide ?: return
        if (_state.value !is GuideState.Running) return
        val step = guide.steps.getOrNull(activeStepIndex)
        val snapshot = GuideSnapshot(
            guideId = guide.id,
            stepId = step?.id ?: StepId(""),
            stepIndex = activeStepIndex,
            source = activeSource,
        )
        publish(GuideState.Paused(snapshot))
        host.clear(animated = false)
    }

    fun resume() {
        val paused = _state.value as? GuideState.Paused ?: return
        val guide = activeGuide ?: return
        if (activeStepIndex !in guide.steps.indices) {
            finish(activeEndReason)
            return
        }
        publish(GuideState.Running(paused.snapshot))
        activeEndReason = GuideEndReason.Completed
        refreshCurrent()
    }

    fun refreshTarget() {
        if (_state.value is GuideState.Running) refreshCurrent()
    }

    fun stop() {
        if (activeGuide != null) finish(GuideEndReason.Stopped)
    }

    fun snapshot(): GuideSnapshot? {
        val guide = activeGuide ?: return null
        val step = guide.steps.getOrNull(activeStepIndex) ?: return null
        return GuideSnapshot(guide.id, step.id, activeStepIndex, activeSource)
    }

    fun restore(snapshot: GuideSnapshot?): Boolean {
        if (snapshot == null) return false
        val existing = activeGuide
        if (existing != null) return existing.id == snapshot.guideId
        val definition = catalog.get(snapshot.guideId) ?: return false
        if (definition.steps.isEmpty()) return false
        val foundIndex = definition.steps.indexOfFirst { it.id == snapshot.stepId }
        val index = if (foundIndex >= 0) {
            foundIndex
        } else {
            snapshot.stepIndex.coerceIn(0, definition.steps.lastIndex)
        }
        activeGuide = definition
        activeSource = snapshot.source
        activeStepIndex = index
        activeOnEnd = null
        val step = definition.steps[index]
        publish(GuideState.Running(GuideSnapshot(definition.id, step.id, index, snapshot.source)))
        activeEndReason = GuideEndReason.Completed
        refreshCurrent()
        return true
    }

    private fun hasEligibleAfter(guide: GuideDefinition, index: Int): Boolean {
        for (i in index + 1 until guide.steps.size) {
            val candidate = guide.steps[i]
            if (candidate.condition.isMet() && candidate.target.resolve() !is TargetLookup.Missing) {
                return true
            }
        }
        return false
    }

    private fun seekAndRender(startIndex: Int, endReason: GuideEndReason) {
        val guide = activeGuide ?: return
        activeEndReason = endReason
        var index = startIndex
        while (index in guide.steps.indices) {
            val step = guide.steps[index]
            if (!step.condition.isMet()) {
                index++
                continue
            }
            when (val lookup = step.target.resolve()) {
                is TargetLookup.Ready -> {
                    activeStepIndex = index
                    publish(
                        GuideState.Running(
                            GuideSnapshot(guide.id, step.id, index, activeSource)
                        )
                    )
                    renderStep(guide, index, lookup.target)
                    return
                }

                TargetLookup.Pending -> {
                    activeStepIndex = index
                    publish(
                        GuideState.Running(
                            GuideSnapshot(guide.id, step.id, index, activeSource)
                        )
                    )
                    host.clear(animated = false)
                    scheduleRefresh(guide, index)
                    return
                }

                TargetLookup.Missing -> index++
            }
        }
        finish(endReason)
    }

    private fun refreshCurrent() {
        val guide = activeGuide ?: return
        if (_state.value !is GuideState.Running) return
        val index = activeStepIndex
        if (index !in guide.steps.indices) {
            finish(activeEndReason)
            return
        }
        val step = guide.steps[index]
        if (!step.condition.isMet()) {
            seekAndRender(index + 1, activeEndReason)
            return
        }
        when (val lookup = step.target.resolve()) {
            is TargetLookup.Ready -> renderStep(guide, index, lookup.target)
            TargetLookup.Pending -> scheduleRefresh(guide, index)
            TargetLookup.Missing -> seekAndRender(index + 1, activeEndReason)
        }
    }

    private fun scheduleRefresh(guide: GuideDefinition, index: Int) {
        host.postAfterLayout {
            if (activeGuide !== guide) return@postAfterLayout
            val current = _state.value
            if (current !is GuideState.Running) return@postAfterLayout
            if (activeStepIndex != index) return@postAfterLayout
            refreshCurrent()
        }
    }

    private fun renderStep(guide: GuideDefinition, index: Int, target: ResolvedTarget) {
        val step = guide.steps[index]
        var stepCount = 0
        var stepNumber = 0
        var hasAfter = false
        guide.steps.forEachIndexed { i, candidate ->
            if (candidate.condition.isMet() &&
                candidate.target.resolve() !is TargetLookup.Missing
            ) {
                stepCount++
                if (i <= index) stepNumber = stepCount
                if (i > index) hasAfter = true
            }
        }
        if (stepCount == 0) {
            stepCount = 1
            stepNumber = 1
        }
        if (stepNumber == 0) stepNumber = 1
        host.render(
            GuideRenderModel(
                guideId = guide.id,
                stepId = step.id,
                title = step.title,
                body = step.body,
                stepNumber = stepNumber,
                stepCount = stepCount,
                isLast = !hasAfter,
                target = target,
                placement = step.placement,
                animate = host.animationsEnabled(),
            )
        )
    }

    private fun finish(reason: GuideEndReason) {
        val guide = activeGuide ?: return
        val callback = activeOnEnd
        activeGuide = null
        activeOnEnd = null
        activeStepIndex = 0
        val animated = reason != GuideEndReason.Superseded && host.animationsEnabled()
        host.clear(animated)
        when (reason) {
            GuideEndReason.Completed,
            GuideEndReason.Skipped,
            GuideEndReason.CancelledByBack,
            GuideEndReason.Stopped -> progress.markSeen(guide.id)

            GuideEndReason.Superseded,
            GuideEndReason.NoStepsAvailable -> Unit
        }
        publish(GuideState.Idle)
        callback?.invoke(reason)
    }

    private fun publish(newState: GuideState) {
        _state.value = newState
        stateListeners.toList().forEach { it(newState) }
    }
}
