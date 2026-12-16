package apk.mavier.dguitar

import apk.mavier.dguitar.presentation.guide.GuideCatalog
import apk.mavier.dguitar.presentation.guide.GuideCondition
import apk.mavier.dguitar.presentation.guide.GuideController
import apk.mavier.dguitar.presentation.guide.GuideDefinition
import apk.mavier.dguitar.presentation.guide.GuideEndReason
import apk.mavier.dguitar.presentation.guide.GuideHost
import apk.mavier.dguitar.presentation.guide.GuideId
import apk.mavier.dguitar.presentation.guide.GuideLaunchPolicy
import apk.mavier.dguitar.presentation.guide.GuideLaunchSource
import apk.mavier.dguitar.presentation.guide.GuideRect
import apk.mavier.dguitar.presentation.guide.GuideRenderModel
import apk.mavier.dguitar.presentation.guide.GuideState
import apk.mavier.dguitar.presentation.guide.GuideStep
import apk.mavier.dguitar.presentation.guide.InMemoryGuideProgressStore
import apk.mavier.dguitar.presentation.guide.PulseHintController
import apk.mavier.dguitar.presentation.guide.PulseHost
import apk.mavier.dguitar.presentation.guide.PulseRenderModel
import apk.mavier.dguitar.presentation.guide.PulseSpec
import apk.mavier.dguitar.presentation.guide.ResolvedTarget
import apk.mavier.dguitar.presentation.guide.StepId
import apk.mavier.dguitar.presentation.guide.TargetLookup
import apk.mavier.dguitar.presentation.guide.TargetResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideControllerTest {

    private class FakeGuideHost(var animations: Boolean = true) : GuideHost {
        val rendered = mutableListOf<GuideRenderModel>()
        val clears = mutableListOf<Boolean>()
        val pendingLayoutActions = ArrayDeque<() -> Unit>()

        override fun animationsEnabled(): Boolean = animations

        override fun render(model: GuideRenderModel) {
            rendered.add(model)
        }

        override fun clear(animated: Boolean) {
            clears.add(animated)
        }

        override fun postAfterLayout(action: () -> Unit) {
            pendingLayoutActions.addLast(action)
        }
    }

    private class FakePulseHost : PulseHost {
        val shown = mutableListOf<PulseRenderModel>()
        var hidden = 0
        val pendingLayoutActions = ArrayDeque<() -> Unit>()

        override fun animationsEnabled(): Boolean = true

        override fun show(model: PulseRenderModel) {
            shown.add(model)
        }

        override fun hide() {
            hidden++
        }

        override fun postAfterLayout(action: () -> Unit) {
            pendingLayoutActions.addLast(action)
        }
    }

    private fun readyTarget(): TargetResolver = TargetResolver {
        TargetLookup.Ready(
            ResolvedTarget(GuideRect(0f, 0f, 100f, 50f), paddingPx = 0f)
        )
    }

    private fun step(
        id: String,
        target: TargetResolver = readyTarget(),
        condition: GuideCondition = GuideCondition { true }
    ) = GuideStep(
        id = StepId(id),
        title = "Title $id",
        body = "Body $id",
        target = target,
        condition = condition
    )

    private fun guide(id: String, vararg steps: GuideStep) =
        GuideDefinition(GuideId(id), steps.toList())

    private fun controller(
        vararg guides: GuideDefinition,
        host: FakeGuideHost = FakeGuideHost(),
        progress: InMemoryGuideProgressStore = InMemoryGuideProgressStore()
    ) = Triple(
        GuideController(GuideCatalog.of(*guides), host, progress),
        host,
        progress
    )

    @Test
    fun startRunsGuideAndMarksItSeenOnlyWhenFinished() {
        val (controller, host, progress) = controller(
            guide("home", step("one"), step("two"))
        )

        assertTrue(controller.start(GuideId("home"), GuideLaunchSource.FirstRun))
        assertEquals(1, host.rendered.size)
        assertEquals(StepId("one"), host.rendered.first().stepId)
        assertEquals(1, host.rendered.first().stepNumber)
        assertEquals(2, host.rendered.first().stepCount)
        assertFalse(host.rendered.first().isLast)
        assertFalse(progress.isSeen(GuideId("home")))

        controller.next()
        assertEquals(StepId("two"), host.rendered.last().stepId)
        assertEquals(2, host.rendered.last().stepNumber)
        assertTrue(host.rendered.last().isLast)
        assertFalse(progress.isSeen(GuideId("home")))

        controller.next()
        assertTrue(progress.isSeen(GuideId("home")))
        assertTrue(controller.state.value is GuideState.Idle)
        assertTrue(host.clears.isNotEmpty())
    }

    @Test
    fun onlyIfUnseenSkipsAlreadySeenGuide() {
        val (controller, host, progress) = controller(guide("home", step("one")))
        progress.markSeen(GuideId("home"))

        assertFalse(
            controller.start(
                GuideId("home"),
                GuideLaunchSource.FirstRun,
                GuideLaunchPolicy.OnlyIfUnseen
            )
        )
        assertTrue(host.rendered.isEmpty())
        assertTrue(controller.state.value is GuideState.Idle)
    }

    @Test
    fun skipAndBackMarkGuideAsSeen() {
        val (controller, _, progress) = controller(guide("one", step("a"), step("b")))
        controller.start(GuideId("one"))
        controller.skip()
        assertTrue(progress.isSeen(GuideId("one")))

        val (controller2, _, progress2) = controller(guide("two", step("a"), step("b")))
        controller2.start(GuideId("two"))
        assertTrue(controller2.handleBack())
        assertTrue(progress2.isSeen(GuideId("two")))
        assertFalse(controller2.handleBack())
    }

    @Test
    fun stopMarksSeenButSupersededDoesNot() {
        val (controller, _, progress) = controller(
            guide("first", step("a")),
            guide("second", step("b"))
        )
        controller.start(GuideId("first"))
        controller.start(GuideId("second"))
        assertFalse(progress.isSeen(GuideId("first")))
        assertTrue(controller.state.value is GuideState.Running)
        assertEquals(GuideId("second"), (controller.state.value as GuideState.Running).snapshot.guideId)

        controller.stop()
        assertTrue(progress.isSeen(GuideId("second")))
    }

    @Test
    fun missingTargetsAreSkippedAndEmptyGuideIsNotMarkedSeen() {
        val missing = TargetResolver { TargetLookup.Missing }
        val (controller, host, progress) = controller(
            guide("mixed", step("skip", missing), step("keep"))
        )
        controller.start(GuideId("mixed"))
        assertEquals(1, host.rendered.size)
        assertEquals(StepId("keep"), host.rendered.first().stepId)
        assertTrue(host.rendered.first().isLast)
        controller.next()
        assertTrue(progress.isSeen(GuideId("mixed")))

        val (emptyController, emptyHost, emptyProgress) =
            controller(guide("none", step("gone", missing)))
        emptyController.start(GuideId("none"))
        assertTrue(emptyHost.rendered.isEmpty())
        assertFalse(emptyProgress.isSeen(GuideId("none")))
    }

    @Test
    fun conditionsHideStepsAndCountOnlyEligibleOnes() {
        val (controller, host, _) = controller(
            guide(
                "cond",
                step("one"),
                step("hidden", condition = GuideCondition { false }),
                step("two")
            )
        )
        controller.start(GuideId("cond"))
        assertEquals(2, host.rendered.first().stepCount)
        controller.next()
        assertEquals(StepId("two"), host.rendered.last().stepId)
        assertEquals(2, host.rendered.last().stepNumber)
        assertTrue(host.rendered.last().isLast)
    }

    @Test
    fun pendingTargetRetriesAfterLayout() {
        var ready = false
        val lazy = TargetResolver {
            if (ready) readyTarget().resolve() else TargetLookup.Pending
        }
        val (controller, host, _) = controller(guide("lazy", step("one", lazy)))
        controller.start(GuideId("lazy"))
        assertTrue(host.rendered.isEmpty())
        assertEquals(1, host.pendingLayoutActions.size)

        ready = true
        host.pendingLayoutActions.removeFirst().invoke()
        assertEquals(1, host.rendered.size)
        assertEquals(StepId("one"), host.rendered.first().stepId)
    }

    @Test
    fun pauseAndResumeKeepCurrentStep() {
        val (controller, host, _) = controller(guide("g", step("one"), step("two")))
        controller.start(GuideId("g"))
        controller.next()
        assertEquals(2, host.rendered.size)

        controller.pause()
        assertTrue(controller.state.value is GuideState.Paused)
        val rendersBeforeResume = host.rendered.size
        controller.resume()
        assertEquals(rendersBeforeResume + 1, host.rendered.size)
        assertEquals(StepId("two"), host.rendered.last().stepId)
        assertTrue(controller.state.value is GuideState.Running)
    }

    @Test
    fun snapshotRestoresSameStepInNewController() {
        val definition = guide("g", step("one"), step("two"), step("three"))
        val (first, _, _) = controller(definition)
        first.start(GuideId("g"), GuideLaunchSource.Settings)
        first.next()
        val snapshot = first.snapshot()
        assertNotNull(snapshot)
        assertEquals(StepId("two"), snapshot!!.stepId)

        val (second, secondHost, _) = controller(definition)
        assertTrue(second.restore(snapshot))
        assertEquals(1, secondHost.rendered.size)
        assertEquals(StepId("two"), secondHost.rendered.first().stepId)
        assertEquals(2, secondHost.rendered.first().stepNumber)
        assertTrue(second.restore(snapshot))
    }

    @Test
    fun restoreReturnsFalseForUnknownGuide() {
        val (controller, _, _) = controller(guide("other", step("one")))
        val (other, _, _) = controller(guide("g", step("one")))
        other.start(GuideId("g"))
        assertFalse(controller.restore(other.snapshot()))
    }

    @Test
    fun pulseFollowsSpecSuppressionAndMissingTargets() {
        val host = FakePulseHost()
        val pulse = PulseHintController(host)
        var active = true
        var targetReady = true
        val target = TargetResolver {
            if (targetReady) readyTarget().resolve() else TargetLookup.Missing
        }
        pulse.setSpec(PulseSpec(target, GuideCondition { active }))
        assertEquals(1, host.shown.size)
        assertTrue(pulse.isVisible.value)

        active = false
        pulse.refresh()
        assertEquals(1, host.shown.size)
        assertFalse(pulse.isVisible.value)

        active = true
        targetReady = false
        pulse.refresh()
        assertFalse(pulse.isVisible.value)
        assertTrue(host.shown.size == 1)

        targetReady = true
        pulse.refresh()
        assertEquals(2, host.shown.size)
        assertTrue(pulse.isVisible.value)

        pulse.setSpec(null)
        assertFalse(pulse.isVisible.value)
    }
}
