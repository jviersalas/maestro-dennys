package apk.mavier.dguitar.presentation.learning

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import apk.mavier.dguitar.R
import apk.mavier.dguitar.databinding.ActivityLearningMenuBinding
import apk.mavier.dguitar.databinding.ItemLearningModuleFlipBinding
import apk.mavier.dguitar.domain.di.DependencyProvider
import apk.mavier.dguitar.domain.model.Tunings
import apk.mavier.dguitar.domain.model.ViewMode
import apk.mavier.dguitar.domain.repository.SettingsRepository
import apk.mavier.dguitar.presentation.circle.CircleOfFifthsActivity
import apk.mavier.dguitar.presentation.common.instrumentLabel
import apk.mavier.dguitar.presentation.guide.BubblePlacement
import apk.mavier.dguitar.presentation.guide.GuideCatalog
import apk.mavier.dguitar.presentation.guide.GuideCondition
import apk.mavier.dguitar.presentation.guide.GuideDefinition
import apk.mavier.dguitar.presentation.guide.GuideIds
import apk.mavier.dguitar.presentation.guide.GuideLaunchPolicy
import apk.mavier.dguitar.presentation.guide.GuideLaunchSource
import apk.mavier.dguitar.presentation.guide.GuideStep
import apk.mavier.dguitar.presentation.guide.PulseSpec
import apk.mavier.dguitar.presentation.guide.StepId
import apk.mavier.dguitar.presentation.guide.android.GuideUi
import apk.mavier.dguitar.presentation.guide.android.Guides
import apk.mavier.dguitar.presentation.guide.android.SettingsGuideProgressStore
import apk.mavier.dguitar.presentation.guide.android.guideSnapshot
import apk.mavier.dguitar.presentation.guide.android.putGuideSnapshot
import apk.mavier.dguitar.presentation.guide.android.takeGuideRequest
import apk.mavier.dguitar.presentation.guide.android.viewTarget
import apk.mavier.dguitar.presentation.improvisation.ImprovisationActivity
import apk.mavier.dguitar.presentation.main.MainActivity
import apk.mavier.dguitar.presentation.modulation.ModulationActivity
import apk.mavier.dguitar.presentation.onboarding.InstrumentActivity
import apk.mavier.dguitar.presentation.songbook.SongbookActivity
import apk.mavier.dguitar.presentation.tuner.TunerActivity
import apk.mavier.dguitar.presentation.ui.applySystemBarInsets

class LearningMenuActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLearningMenuBinding
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var guideUi: GuideUi
    private var anyCardSelected = false
    private var firstEnabledCardIndex = 0
    private var pulseHintAnimator: ObjectAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLearningMenuBinding.inflate(layoutInflater)
        setContentView(binding.root)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding.root.applySystemBarInsets()

        settingsRepository = (application as DependencyProvider).settingsRepository
        guideUi = Guides.attach(
            activity = this,
            catalog = homeCatalog(),
            progress = SettingsGuideProgressStore(settingsRepository)
        )
        guideUi.pulse.setSpec(
            PulseSpec(
                target = viewTarget({ firstEnabledCardView() }, paddingDp = 4f),
                activeWhen = GuideCondition { !anyCardSelected }
            )
        )
        binding.helpButton.setOnClickListener {
            guideUi.guides.start(
                GuideIds.HOME,
                GuideLaunchSource.Manual,
                GuideLaunchPolicy.Always
            )
        }
        binding.changeInstrumentButton.setOnClickListener {
            startActivity(Intent(this, InstrumentActivity::class.java))
        }
        render()
        startInitialGuide(savedInstanceState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.takeGuideRequest()?.let { request ->
            guideUi.guides.start(request.guideId, request.source, GuideLaunchPolicy.Always)
        }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putGuideSnapshot(guideUi.guides.snapshot())
    }

    override fun onDestroy() {
        pulseHintAnimator?.cancel()
        pulseHintAnimator = null
        guideUi.close()
        super.onDestroy()
    }

    private fun homeCatalog(): GuideCatalog = GuideCatalog.of(
        GuideDefinition(
            id = GuideIds.HOME,
            steps = listOf(
                GuideStep(
                    id = StepId("cards"),
                    title = getString(R.string.guide_home_cards_title),
                    body = getString(R.string.guide_home_cards_body),
                    target = viewTarget({ firstEnabledCardView() }, paddingDp = 4f),
                    placement = BubblePlacement.Auto
                ),
                GuideStep(
                    id = StepId("instrument"),
                    title = getString(R.string.guide_home_instrument_title),
                    body = getString(R.string.guide_home_instrument_body),
                    target = viewTarget({ binding.changeInstrumentButton })
                ),
                GuideStep(
                    id = StepId("help"),
                    title = getString(R.string.guide_home_help_title),
                    body = getString(R.string.guide_home_help_body),
                    target = viewTarget({ binding.helpButton })
                )
            )
        )
    )

    private fun startInitialGuide(savedInstanceState: Bundle?) {
        val restored = savedInstanceState?.guideSnapshot()
            ?.let { guideUi.guides.restore(it) } == true
        if (restored) return
        val request = intent.takeGuideRequest()
        if (request != null) {
            guideUi.guides.start(request.guideId, request.source, GuideLaunchPolicy.Always)
            return
        }
        guideUi.guides.start(
            GuideIds.HOME,
            GuideLaunchSource.FirstRun,
            GuideLaunchPolicy.OnlyIfUnseen
        )
    }

    private fun firstEnabledCardView(): View? {
        val row = binding.modulesRow
        if (firstEnabledCardIndex !in 0 until row.childCount) return null
        return row.getChildAt(firstEnabledCardIndex)
    }

    private fun render() {
        val config = settingsRepository.load()
        val guitar = config.tuning.strings.size >= 6
        binding.menuSubtitle.text = getString(
            R.string.learning_menu_subtitle,
            instrumentLabel(config.tuning.strings.size)
        )

        val modules = LearningModuleCatalog.modules(guitar)
        firstEnabledCardIndex = modules.indexOfFirst { it.enabled }.coerceAtLeast(0)
        anyCardSelected = false

        val row = binding.modulesRow
        row.removeAllViews()
        val flipCards = mutableListOf<ModuleFlipCard>()
        for (module in modules) {
            val card = ItemLearningModuleFlipBinding.inflate(layoutInflater, row, false)
            card.moduleImage.setImageResource(module.imageRes)
            card.backTitle.setText(module.titleRes)
            card.backDescription.setText(module.descriptionRes)
            card.root.contentDescription = buildString {
                append(getString(module.titleRes))
                append(". ")
                append(getString(module.descriptionRes))
                if (!module.enabled) {
                    append(". ")
                    append(getString(R.string.module_chords_bass))
                }
            }
            val flipCard = ModuleFlipCard(
                binding = card,
                enabled = module.enabled,
                onOpen = { open(module.destination) },
                onDisabled = {
                    Toast.makeText(
                        this,
                        R.string.module_chords_bass,
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onRevealed = { revealed ->
                    flipCards.forEach { other ->
                        if (other !== revealed) other.collapse()
                    }
                },
                onFlipStateChanged = {
                    anyCardSelected = flipCards.any { it.isShowingBack() }
                    updatePulseState()
                }
            )
            flipCards.add(flipCard)
            row.addView(card.root)
        }
        updatePulseState()
    }

    private fun updatePulseState() {
        guideUi.pulse.refresh()
        val showHint = !anyCardSelected
        binding.menuPulseHint.visibility = if (showHint) View.VISIBLE else View.GONE
        pulseHintAnimator?.cancel()
        pulseHintAnimator = null
        binding.menuPulseHint.alpha = 1f
        if (showHint && systemAnimationsEnabled()) {
            pulseHintAnimator =
                ObjectAnimator.ofFloat(binding.menuPulseHint, View.ALPHA, 1f, 0.35f).apply {
                    duration = 750L
                    repeatCount = ValueAnimator.INFINITE
                    repeatMode = ValueAnimator.REVERSE
                    start()
                }
        }
    }

    private fun systemAnimationsEnabled(): Boolean =
        runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)

    private fun open(destination: LearningDestination) {
        when (destination) {
            LearningDestination.MAIN_CHORDS -> openMain(ViewMode.CHORD)
            LearningDestination.MAIN_SCALES -> openMain(ViewMode.SCALE)
            LearningDestination.MAIN_GUIDED_PROGRESSION ->
                openMain(ViewMode.SCALE, openGuided = true)
            LearningDestination.IMPROVISATION -> openImprovisation()
            LearningDestination.SONGBOOK -> openSongbook()
            LearningDestination.CIRCLE_OF_FIFTHS -> openCircleOfFifths()
            LearningDestination.MODULATION -> openModulation()
            LearningDestination.TUNER -> openTuner()
        }
    }

    private fun openMain(mode: ViewMode, openGuided: Boolean = false) {
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_MODE, mode.name)
                if (openGuided) putExtra(MainActivity.EXTRA_OPEN_GUIDED, true)
            }
        )
    }

    private fun openModulation() {
        startActivity(Intent(this, ModulationActivity::class.java))
    }

    private fun openCircleOfFifths() {
        startActivity(Intent(this, CircleOfFifthsActivity::class.java))
    }

    private fun openImprovisation() {
        startActivity(Intent(this, ImprovisationActivity::class.java))
    }

    private fun openSongbook() {
        startActivity(Intent(this, SongbookActivity::class.java))
    }

    private fun openTuner() {
        val config = settingsRepository.load()
        startActivity(
            Intent(this, TunerActivity::class.java).apply {
                putExtra(TunerActivity.EXTRA_TUNING, Tunings.all.indexOf(config.tuning))
                putExtra(TunerActivity.EXTRA_FLATS, config.useFlats)
            }
        )
    }
}
