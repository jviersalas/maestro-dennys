package apk.mavier.dguitar.presentation.guide

/** Stable identifier for a guide. Versioned values let a guide be re-shown when it changes. */
@JvmInline
value class GuideId(val value: String)

@JvmInline
value class StepId(val value: String)

data class GuideRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

sealed interface HighlightShape {
    data object Rounded : HighlightShape
    data class RoundedRect(val cornerRadiusPx: Float) : HighlightShape
    data object Circle : HighlightShape
}

/** Target bounds in window coordinates, plus extra padding applied around them. */
data class ResolvedTarget(
    val bounds: GuideRect,
    val shape: HighlightShape = HighlightShape.Rounded,
    val paddingPx: Float = 0f,
)

sealed interface TargetLookup {
    data class Ready(val target: ResolvedTarget) : TargetLookup
    data object Pending : TargetLookup
    data object Missing : TargetLookup
}

fun interface TargetResolver {
    fun resolve(): TargetLookup
}

fun interface GuideCondition {
    fun isMet(): Boolean
}

enum class BubblePlacement { Auto, Above, Below, Start, End, Center }

fun targetOf(block: () -> ResolvedTarget?): TargetResolver =
    TargetResolver { block()?.let(TargetLookup::Ready) ?: TargetLookup.Missing }

data class GuideStep(
    val id: StepId,
    val title: String,
    val body: String,
    val target: TargetResolver,
    val condition: GuideCondition = GuideCondition { true },
    val placement: BubblePlacement = BubblePlacement.Auto,
)

data class GuideDefinition(
    val id: GuideId,
    val steps: List<GuideStep>,
)

interface GuideCatalog {
    fun get(id: GuideId): GuideDefinition?
    fun all(): List<GuideDefinition>

    companion object {
        fun of(vararg guides: GuideDefinition): GuideCatalog = object : GuideCatalog {
            private val items = guides.toList()

            override fun get(id: GuideId): GuideDefinition? =
                items.firstOrNull { it.id == id }

            override fun all(): List<GuideDefinition> = items
        }
    }
}

enum class GuideLaunchSource { FirstRun, Manual, Settings }
enum class GuideLaunchPolicy { Always, OnlyIfUnseen }

sealed interface GuideEndReason {
    data object Completed : GuideEndReason
    data object Skipped : GuideEndReason
    data object CancelledByBack : GuideEndReason
    data object Stopped : GuideEndReason
    data object Superseded : GuideEndReason
    data object NoStepsAvailable : GuideEndReason
}

/** Persistent "seen" state. Kept as a port so the core stays JVM-testable. */
interface GuideProgressStore {
    fun isSeen(id: GuideId): Boolean
    fun markSeen(id: GuideId)
    fun clear(id: GuideId)
    fun clearAll()
}

class InMemoryGuideProgressStore : GuideProgressStore {
    private val seen = mutableSetOf<GuideId>()

    override fun isSeen(id: GuideId): Boolean = id in seen
    override fun markSeen(id: GuideId) { seen.add(id) }
    override fun clear(id: GuideId) { seen.remove(id) }
    override fun clearAll() { seen.clear() }
}

data class GuideSnapshot(
    val guideId: GuideId,
    val stepId: StepId,
    val stepIndex: Int,
    val source: GuideLaunchSource,
)

data class GuideRequest(
    val guideId: GuideId,
    val source: GuideLaunchSource = GuideLaunchSource.Manual,
)

data class GuideRenderModel(
    val guideId: GuideId,
    val stepId: StepId,
    val title: String,
    val body: String,
    val stepNumber: Int,
    val stepCount: Int,
    val isLast: Boolean,
    val target: ResolvedTarget,
    val placement: BubblePlacement,
    val animate: Boolean,
)

sealed interface GuideState {
    data object Idle : GuideState
    data class Running(val snapshot: GuideSnapshot) : GuideState
    data class Paused(val snapshot: GuideSnapshot) : GuideState
}

/** Rendering port implemented by the Android adapter (and by fakes in tests). */
interface GuideHost {
    fun animationsEnabled(): Boolean
    fun render(model: GuideRenderModel)
    fun clear(animated: Boolean)
    fun postAfterLayout(action: () -> Unit)
}

data class PulseSpec(
    val target: TargetResolver,
    val activeWhen: GuideCondition = GuideCondition { true },
)

data class PulseRenderModel(
    val target: ResolvedTarget,
    val animate: Boolean,
)

interface PulseHost {
    fun animationsEnabled(): Boolean
    fun show(model: PulseRenderModel)
    fun hide()
    fun postAfterLayout(action: () -> Unit)
}
