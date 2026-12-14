package apk.mavier.dguitar.presentation.tuner

import apk.mavier.dguitar.R

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import apk.mavier.dguitar.core.audio.PitchAnalyzer
import apk.mavier.dguitar.core.audio.PitchDetector
import apk.mavier.dguitar.databinding.ActivityTunerBinding
import apk.mavier.dguitar.domain.di.DependencyProvider
import apk.mavier.dguitar.domain.model.Pitch
import apk.mavier.dguitar.domain.model.TunerCentsSmoother
import apk.mavier.dguitar.domain.model.TunerGuidance
import apk.mavier.dguitar.domain.model.TunerGuidanceResolver
import apk.mavier.dguitar.domain.model.TunerMath
import apk.mavier.dguitar.domain.model.TunerTargetLock
import apk.mavier.dguitar.domain.model.TunerTargetResolver
import apk.mavier.dguitar.domain.model.Tunings
import apk.mavier.dguitar.presentation.guide.GuideCatalog
import apk.mavier.dguitar.presentation.guide.GuideDefinition
import apk.mavier.dguitar.presentation.guide.GuideIds
import apk.mavier.dguitar.presentation.guide.GuideLaunchPolicy
import apk.mavier.dguitar.presentation.guide.GuideLaunchSource
import apk.mavier.dguitar.presentation.guide.GuideStep
import apk.mavier.dguitar.presentation.guide.StepId
import apk.mavier.dguitar.presentation.guide.android.GuideUi
import apk.mavier.dguitar.presentation.guide.android.Guides
import apk.mavier.dguitar.presentation.guide.android.SettingsGuideProgressStore
import apk.mavier.dguitar.presentation.guide.android.guideSnapshot
import apk.mavier.dguitar.presentation.guide.android.putGuideSnapshot
import apk.mavier.dguitar.presentation.guide.android.takeGuideRequest
import apk.mavier.dguitar.presentation.guide.android.viewTarget
import apk.mavier.dguitar.presentation.theme.NoteColorProvider
import kotlin.math.abs
import kotlin.math.roundToInt

class TunerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_TUNING = "tuning_index"
        const val EXTRA_FLATS = "use_flats"
        private const val REQUEST_AUDIO = 501
        private const val MIN_CONFIDENCE = 0.25f
        private const val HOLD_TIMEOUT_MS = 1_600L
        private const val STABLE_DURATION_MS = 500L
    }

    private lateinit var binding: ActivityTunerBinding
    private lateinit var guideProgress: SettingsGuideProgressStore
    private lateinit var guideUi: GuideUi
    private val detector = PitchDetector()
    private val stringButtons = mutableListOf<TextView>()

    private var tuning = Tunings.STANDARD
    private var useFlats = false

    private var selectedStringIndex: Int? = null
    private val targetLock = TunerTargetLock(requiredBlocks = 2)
    private val centsSmoother = TunerCentsSmoother()
    private var lastValidReadingAt = 0L
    private var stableSince = 0L
    private var isStable = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTunerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val settingsRepository = (application as DependencyProvider).settingsRepository
        guideProgress = SettingsGuideProgressStore(settingsRepository)
        guideUi = Guides.attach(this, guideCatalog(), guideProgress)

        tuning = Tunings.all.getOrElse(intent.getIntExtra(EXTRA_TUNING, 0)) { Tunings.STANDARD }
        useFlats = intent.getBooleanExtra(EXTRA_FLATS, false)

        detector.onPitch = { result ->
            runOnUiThread {
                if (!isFinishing && !isDestroyed) handlePitch(result)
            }
        }

        binding.closeButton.setOnClickListener { finish() }
        binding.autoButton.setOnClickListener { startOver() }
        binding.restartButton.setOnClickListener { startOver() }
        binding.permissionButton.setOnClickListener { requestAudioPermission() }
        binding.helpButton.setOnClickListener { replayGuide() }

        buildStringButtons()
        updateStringButtons()
        showIdleReading()
        binding.statusText.text = getString(R.string.listening)

        if (hasAudioPermission()) {
            startListening()
        } else {
            requestAudioPermission()
        }
        startFirstRunGuide(savedInstanceState)
    }

    private fun guideCatalog(): GuideCatalog = GuideCatalog.of(
        GuideDefinition(
            id = GuideIds.TUNER,
            steps = listOf(
                GuideStep(
                    id = StepId("gauge"),
                    title = getString(R.string.guide_tuner_gauge_title),
                    body = getString(R.string.guide_tuner_gauge_body),
                    target = viewTarget({ binding.gauge })
                ),
                GuideStep(
                    id = StepId("strings"),
                    title = getString(R.string.guide_tuner_strings_title),
                    body = getString(R.string.guide_tuner_strings_body),
                    target = viewTarget({ binding.stringRow }, paddingDp = 4f)
                ),
                GuideStep(
                    id = StepId("restart"),
                    title = getString(R.string.guide_tuner_restart_title),
                    body = getString(R.string.guide_tuner_restart_body),
                    target = viewTarget({ binding.restartButton })
                ),
                GuideStep(
                    id = StepId("auto"),
                    title = getString(R.string.guide_tuner_auto_title),
                    body = getString(R.string.guide_tuner_auto_body),
                    target = viewTarget({ binding.autoButton })
                )
            )
        )
    )

    private fun startFirstRunGuide(savedInstanceState: Bundle?) {
        val restored = savedInstanceState?.guideSnapshot()
            ?.let { guideUi.guides.restore(it) } == true
        if (restored) return
        val request = intent.takeGuideRequest()
        if (request != null) {
            guideUi.guides.start(request.guideId, request.source, GuideLaunchPolicy.Always)
            return
        }
        if (savedInstanceState != null) return
        guideUi.guides.start(
            GuideIds.TUNER,
            GuideLaunchSource.FirstRun,
            GuideLaunchPolicy.OnlyIfUnseen
        )
    }

    private fun replayGuide() {
        guideUi.guides.start(
            GuideIds.TUNER,
            GuideLaunchSource.Manual,
            GuideLaunchPolicy.Always
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putGuideSnapshot(guideUi.guides.snapshot())
    }

    override fun onResume() {
        super.onResume()
        if (hasAudioPermission() && !detector.isRunning) {
            startListening()
        }
    }

    override fun onPause() {
        super.onPause()
        detector.stop()
        lastValidReadingAt = 0L
        binding.gauge.updateReading(0f, false)
    }

    override fun onDestroy() {
        if (::guideUi.isInitialized) guideUi.close()
        super.onDestroy()
        detector.stop()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_AUDIO) return

        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startListening()
        } else {
            binding.statusText.text = getString(R.string.microphone_permission_needed)
            binding.permissionButton.visibility = View.VISIBLE
            binding.permissionButton.text = getString(R.string.enable_microphone)
        }
    }

    private fun hasAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun requestAudioPermission() {
        if (hasAudioPermission()) {
            startListening()
            return
        }
        ActivityCompat.requestPermissions(
            this,
            arrayOf(Manifest.permission.RECORD_AUDIO),
            REQUEST_AUDIO
        )
    }

    private fun startListening() {
        binding.permissionButton.visibility = View.GONE
        binding.statusText.visibility = View.VISIBLE
        binding.statusText.text = getString(R.string.listening)
        if (!detector.start()) {
            binding.statusText.text = getString(R.string.microphone_start_failed)
            binding.permissionButton.visibility = View.VISIBLE
            binding.permissionButton.text = getString(R.string.retry)
        }
    }

    private fun buildStringButtons() {
        binding.stringRow.removeAllViews()
        stringButtons.clear()

        for (index in tuning.strings.indices.reversed()) {
            val string = tuning.strings[index]
            val button = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply {
                    marginStart = dp(2)
                    marginEnd = dp(2)
                }
                gravity = Gravity.CENTER
                textSize = 16f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                background = ContextCompat.getDrawable(this@TunerActivity, R.drawable.bg_tuner_string)
                setTextColor(ContextCompat.getColorStateList(this@TunerActivity, R.color.tuner_string_text))
                isClickable = true
                isFocusable = true
                contentDescription = "Cuerda ${string.name(useFlats)}"
                tag = index
                text = string.name(useFlats)
                setOnClickListener {
                    if (selectedStringIndex == index) {
                        selectedStringIndex = null
                        binding.statusText.text = getString(R.string.automatic)
                    } else {
                        selectedStringIndex = index
                        binding.noteText.text = string.name(useFlats)
                        binding.noteText.setTextColor(getColor(R.color.text_primary))
                        binding.centsText.text = getString(R.string.cents_placeholder)
                        binding.centsText.setTextColor(getColor(R.color.text_secondary))
                        binding.statusText.text =
                            getString(R.string.string_status, string.name(useFlats))
                    }
                    binding.guidanceText.text = ""
                    targetLock.reset()
                    centsSmoother.reset()
                    lastValidReadingAt = 0L
                    stableSince = 0L
                    isStable = false
                    binding.inTuneBadge.visibility = View.INVISIBLE
                    updateStringButtons()
                }
            }
            stringButtons.add(button)
            binding.stringRow.addView(button)
        }
    }

    private fun updateStringButtons() {
        val target = selectedStringIndex ?: targetLock.current
        for (button in stringButtons) {
            button.isSelected = (button.tag as? Int) == target
        }
        val auto = selectedStringIndex == null
        binding.autoButton.alpha = if (auto) 1f else 0.55f
        binding.autoButton.isSelected = auto
        binding.autoButton.contentDescription =
            if (auto) getString(R.string.auto_mode_on) else getString(R.string.auto_mode_off)
    }

    private fun showIdleReading() {
        stableSince = 0L
        isStable = false
        binding.inTuneBadge.visibility = View.INVISIBLE
        binding.noteText.text = getString(R.string.note_placeholder)
        binding.noteText.setTextColor(getColor(R.color.text_primary))
        binding.guidanceText.text = ""
        binding.centsText.text = getString(R.string.cents_placeholder)
        binding.centsText.setTextColor(getColor(R.color.text_secondary))
        binding.gauge.updateReading(0f, false)
    }

    private fun startOver() {
        selectedStringIndex = null
        targetLock.reset()
        centsSmoother.reset()
        lastValidReadingAt = 0L
        stableSince = 0L
        isStable = false
        binding.inTuneBadge.visibility = View.INVISIBLE
        binding.noteText.text = getString(R.string.note_placeholder)
        binding.noteText.setTextColor(getColor(R.color.text_primary))
        binding.guidanceText.text = ""
        binding.centsText.text = getString(R.string.cents_placeholder)
        binding.centsText.setTextColor(getColor(R.color.text_secondary))
        binding.gauge.reset()
        binding.statusText.text = getString(R.string.automatic)
        updateStringButtons()
    }

    private fun guidanceColor(cents: Double): Int = when {
        abs(cents) <= 5.0 -> getColor(R.color.success)
        abs(cents) <= 20.0 -> getColor(R.color.circle_active)
        else -> getColor(R.color.danger)
    }

    private fun handlePitch(result: PitchAnalyzer.Result?) {
        if (result == null || result.confidence < MIN_CONFIDENCE || result.frequency <= 0.0) {
            holdOrClear()
            return
        }

        val now = SystemClock.elapsedRealtime()
        val frequency = result.frequency
        val candidate = resolveTarget(frequency)
        if (candidate == null) {
            holdOrClear()
            return
        }

        val targetIndex = if (selectedStringIndex != null) {
            candidate
        } else {
            val confirmed = targetLock.confirm(candidate)
            if (confirmed == null) {
                if (targetLock.current != null) holdOrClear()
                return
            }
            confirmed
        }

        val targetString = tuning.strings[targetIndex]
        val targetFrequency = Pitch.frequency(targetString.openMidi)
        val rawCents = TunerMath.wrappedCents(frequency, targetFrequency)
        val cents = centsSmoother.update(targetIndex, rawCents)
        lastValidReadingAt = now
        val inTune = TunerMath.isInTune(cents)

        if (inTune) {
            if (stableSince == 0L) stableSince = now
        } else {
            stableSince = 0L
        }
        isStable = inTune && stableSince != 0L && now - stableSince >= STABLE_DURATION_MS

        val accent = guidanceColor(cents)
        binding.noteText.text = targetString.name(useFlats)
        binding.noteText.setTextColor(
            if (isStable) {
                getColor(R.color.success)
            } else {
                NoteColorProvider.noteColor(Pitch.pitchClass(targetString.openMidi))
            }
        )
        binding.guidanceText.text = when (TunerGuidanceResolver.resolve(cents)) {
            TunerGuidance.TUNE_UP -> getString(R.string.tuner_tune_up)
            TunerGuidance.TUNE_DOWN -> getString(R.string.tuner_tune_down)
            TunerGuidance.IN_TUNE -> getString(R.string.tuner_in_tune_hint)
        }
        binding.guidanceText.setTextColor(accent)
        binding.centsText.text = TunerMath.formatCents(cents)
        binding.centsText.setTextColor(accent)
        binding.inTuneBadge.visibility = if (isStable) View.VISIBLE else View.INVISIBLE
        binding.statusText.text = if (selectedStringIndex == null) {
            getString(R.string.tuner_auto_status, targetString.name(useFlats))
        } else {
            getString(R.string.string_status, targetString.name(useFlats))
        }
        binding.gauge.updateReading(cents.toFloat(), true)
        updateStringButtons()
    }

    private fun holdOrClear() {
        val now = SystemClock.elapsedRealtime()
        if (lastValidReadingAt != 0L && now - lastValidReadingAt < HOLD_TIMEOUT_MS) {
            return
        }
        handleNoSignal()
    }

    private fun resolveTarget(frequency: Double): Int? =
        TunerTargetResolver.resolve(
            frequency = frequency,
            tuning = tuning,
            selectedStringIndex = selectedStringIndex,
            previousAutoIndex = targetLock.current
        )

    private fun handleNoSignal() {
        lastValidReadingAt = 0L
        targetLock.reset()
        centsSmoother.reset()
        stableSince = 0L
        isStable = false
        binding.inTuneBadge.visibility = View.INVISIBLE
        binding.gauge.updateReading(0f, false)
        binding.guidanceText.text = ""
        binding.centsText.text = getString(R.string.cents_placeholder)
        binding.centsText.setTextColor(getColor(R.color.text_secondary))
        val manualNote = selectedStringIndex?.let { tuning.strings.getOrNull(it)?.name(useFlats) }
        binding.statusText.text = if (manualNote != null) {
            getString(R.string.waiting_status, manualNote)
        } else {
            getString(R.string.listening)
        }
        binding.noteText.setTextColor(getColor(R.color.text_primary))
        updateStringButtons()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
}
