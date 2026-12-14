package apk.mavier.dguitar.presentation.guide.android

import android.app.Activity
import android.app.Dialog
import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import apk.mavier.dguitar.presentation.guide.GuideCatalog
import apk.mavier.dguitar.presentation.guide.GuideController
import apk.mavier.dguitar.presentation.guide.GuideProgressStore
import apk.mavier.dguitar.presentation.guide.GuideState
import apk.mavier.dguitar.presentation.guide.PulseHintController

/**
 * Owns the guide controller and the pulse controller bound to one window
 * (an Activity or a Dialog). Call [close] when the window is destroyed.
 */
class GuideUi internal constructor(
    val guides: GuideController,
    val pulse: PulseHintController,
    private val guideHost: AndroidGuideHost,
    private val pulseHost: AndroidPulseHost,
    private val cleanup: () -> Unit,
) : AutoCloseable {

    override fun close() {
        cleanup()
        pulse.setSpec(null)
        guideHost.detach()
        pulseHost.detach()
    }
}

object Guides {

    /** Installs the overlay on an Activity window. Call it after setContentView. */
    fun attach(
        activity: Activity,
        catalog: GuideCatalog,
        progress: GuideProgressStore,
    ): GuideUi {
        val component = activity as? ComponentActivity
            ?: error("La guía necesita una ComponentActivity")
        val surface = activity.window?.decorView as? ViewGroup
            ?: error("La actividad no tiene vista raíz")
        val guideHost = AndroidGuideHost(surface, activity)
        val pulseHost = AndroidPulseHost(surface, activity)
        val guides = GuideController(catalog, guideHost, progress)
        val pulse = PulseHintController(pulseHost)
        guideHost.onNext = { guides.next() }
        guideHost.onSkip = { guides.skip() }

        val backCallback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                guides.handleBack()
            }
        }
        component.onBackPressedDispatcher.addCallback(component, backCallback)

        val removeStateListener = guides.addStateListener { state ->
            val active = state !is GuideState.Idle
            backCallback.isEnabled = active
            pulse.setSuppressed(active)
        }
        val lifecycleObserver = object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                guides.resume()
            }

            override fun onStop(owner: LifecycleOwner) {
                guides.pause()
            }
        }
        component.lifecycle.addObserver(lifecycleObserver)

        return GuideUi(guides, pulse, guideHost, pulseHost) {
            removeStateListener()
            backCallback.isEnabled = false
            component.lifecycle.removeObserver(lifecycleObserver)
        }
    }

    /** Installs the overlay inside a Dialog window (call it after dialog.show()). */
    fun attach(
        dialog: Dialog,
        catalog: GuideCatalog,
        progress: GuideProgressStore,
    ): GuideUi {
        val surface = dialog.window?.decorView as? ViewGroup
            ?: error("El diálogo no tiene vista raíz")
        val guideHost = AndroidGuideHost(surface, dialog.context)
        val pulseHost = AndroidPulseHost(surface, dialog.context)
        val guides = GuideController(catalog, guideHost, progress)
        val pulse = PulseHintController(pulseHost)
        guideHost.onNext = { guides.next() }
        guideHost.onSkip = { guides.skip() }

        dialog.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && guides.state.value !is GuideState.Idle) {
                if (event.action == KeyEvent.ACTION_UP) guides.handleBack()
                true
            } else {
                false
            }
        }
        val removeStateListener = guides.addStateListener { state ->
            pulse.setSuppressed(state !is GuideState.Idle)
        }
        return GuideUi(guides, pulse, guideHost, pulseHost) {
            removeStateListener()
            dialog.setOnKeyListener(null)
        }
    }
}
