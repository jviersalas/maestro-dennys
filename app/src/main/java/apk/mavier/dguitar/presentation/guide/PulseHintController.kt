package apk.mavier.dguitar.presentation.guide

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Drives the non-interactive pulse hint around the first card. It is a pull-based hint:
 * callers update the spec or call [refresh] when their UI state changes.
 */
class PulseHintController(
    private val host: PulseHost,
) {
    private val _isVisible = MutableStateFlow(false)
    val isVisible: StateFlow<Boolean> = _isVisible

    private var spec: PulseSpec? = null
    private var suppressed = false

    fun setSpec(spec: PulseSpec?) {
        this.spec = spec
        if (spec == null) hide() else refresh()
    }

    fun refresh() {
        val current = spec
        if (current == null || suppressed || !current.activeWhen.isMet()) {
            hide()
            return
        }
        when (val lookup = current.target.resolve()) {
            is TargetLookup.Ready -> {
                host.show(PulseRenderModel(lookup.target, host.animationsEnabled()))
                _isVisible.value = true
            }

            TargetLookup.Pending -> {
                hide()
                host.postAfterLayout { refresh() }
            }

            TargetLookup.Missing -> hide()
        }
    }

    internal fun setSuppressed(value: Boolean) {
        if (suppressed == value) return
        suppressed = value
        if (suppressed) hide() else refresh()
    }

    private fun hide() {
        host.hide()
        _isVisible.value = false
    }
}
