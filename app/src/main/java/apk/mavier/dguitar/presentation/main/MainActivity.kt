package apk.mavier.dguitar.presentation.main

import apk.mavier.dguitar.R

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import apk.mavier.dguitar.core.audio.GuitarSynth
import apk.mavier.dguitar.databinding.ActivityMainBinding
import apk.mavier.dguitar.databinding.DialogScalePickerBinding
import apk.mavier.dguitar.domain.di.DependencyProvider
import apk.mavier.dguitar.domain.model.ChordTheory
import apk.mavier.dguitar.domain.model.FretboardConfig
import apk.mavier.dguitar.domain.model.HarmonicChord
import apk.mavier.dguitar.domain.model.Pitch
import apk.mavier.dguitar.domain.model.ScaleFamilies
import apk.mavier.dguitar.domain.model.ScaleFamily
import apk.mavier.dguitar.domain.model.Scales
import apk.mavier.dguitar.domain.model.SequencePositions
import apk.mavier.dguitar.domain.model.SingleStringScale
import apk.mavier.dguitar.domain.model.SoundProfile
import apk.mavier.dguitar.domain.model.StringSelection
import apk.mavier.dguitar.domain.model.SongChord
import apk.mavier.dguitar.domain.model.SongMeter
import apk.mavier.dguitar.domain.model.StrumDirection
import apk.mavier.dguitar.domain.model.StrumPattern
import apk.mavier.dguitar.domain.model.StrumPatterns
import apk.mavier.dguitar.domain.model.Tunings
import apk.mavier.dguitar.domain.model.ViewMode
import apk.mavier.dguitar.domain.repository.SettingsRepository
import apk.mavier.dguitar.domain.repository.SoundFontRepository
import apk.mavier.dguitar.domain.usecase.BuildGuidedProgressionUseCase
import apk.mavier.dguitar.domain.usecase.BuildHarmonicCircleUseCase
import apk.mavier.dguitar.presentation.common.AudioSession
import apk.mavier.dguitar.presentation.common.ChordAudition
import apk.mavier.dguitar.presentation.common.ChordStringSelectionDialog
import apk.mavier.dguitar.presentation.common.GuidedProgressionsDialogController
import apk.mavier.dguitar.presentation.common.HandlerScheduler
import apk.mavier.dguitar.presentation.common.NoteSequencePlayer
import apk.mavier.dguitar.presentation.common.NoteStep
import apk.mavier.dguitar.presentation.common.SoundFontFamily
import apk.mavier.dguitar.presentation.common.CreditsDialog
import apk.mavier.dguitar.presentation.common.SoundProfileDialogController
import apk.mavier.dguitar.presentation.common.SongChordPickerDialog
import apk.mavier.dguitar.presentation.common.instrumentLabel
import apk.mavier.dguitar.presentation.common.showLabeledMenu
import apk.mavier.dguitar.presentation.common.soundProfileLabel
import apk.mavier.dguitar.presentation.common.toggleGuidedFavorite
import apk.mavier.dguitar.presentation.guide.GuideCatalog
import apk.mavier.dguitar.presentation.guide.GuideDefinition
import apk.mavier.dguitar.presentation.guide.GuideIds
import apk.mavier.dguitar.presentation.guide.GuideLaunchPolicy
import apk.mavier.dguitar.presentation.guide.GuideLaunchSource
import apk.mavier.dguitar.presentation.guide.GuideRequest
import apk.mavier.dguitar.presentation.guide.GuideStep
import apk.mavier.dguitar.presentation.guide.StepId
import apk.mavier.dguitar.presentation.guide.android.GuideUi
import apk.mavier.dguitar.presentation.guide.android.Guides
import apk.mavier.dguitar.presentation.guide.android.SettingsGuideProgressStore
import apk.mavier.dguitar.presentation.guide.android.guideSnapshot
import apk.mavier.dguitar.presentation.guide.android.putGuideRequest
import apk.mavier.dguitar.presentation.guide.android.putGuideSnapshot
import apk.mavier.dguitar.presentation.guide.android.takeGuideRequest
import apk.mavier.dguitar.presentation.guide.android.viewTarget
import apk.mavier.dguitar.presentation.improvisation.ImprovisationActivity
import apk.mavier.dguitar.presentation.learning.LearningMenuActivity
import apk.mavier.dguitar.presentation.theme.ChordColorProvider
import apk.mavier.dguitar.presentation.ui.FretboardView
import apk.mavier.dguitar.presentation.ui.applySystemBarInsets

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var audioSession: AudioSession
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var soundFontRepository: SoundFontRepository
    private lateinit var harmonicCircleUseCase: BuildHarmonicCircleUseCase
    private lateinit var guidedProgressionUseCase: BuildGuidedProgressionUseCase
    private lateinit var harmonicCircleController: HarmonicCircleDialogController
    private lateinit var chordGuideController: ChordGuideDialogController
    private lateinit var chordStringDialog: ChordStringSelectionDialog
    private lateinit var chordPickerDialog: SongChordPickerDialog
    private lateinit var guidedController: GuidedProgressionsDialogController
    private lateinit var soundProfileDialog: SoundProfileDialogController
    private lateinit var guideProgress: SettingsGuideProgressStore
    private lateinit var guideUi: GuideUi
    private lateinit var importSoundFontLauncher: ActivityResultLauncher<Array<String>>
    private var config = FretboardConfig()
    private var selectedStrings: Set<Int>? = null

    private lateinit var sequencePlayer: NoteSequencePlayer
    private lateinit var strumPlayer: NoteSequencePlayer
    private lateinit var chordAudition: ChordAudition
    private var sequencePlaying = false
    private val strumHandler = Handler(Looper.getMainLooper())
    private var strumLoopRunnable: Runnable? = null
    private var strumPracticeActive = false
    private var strumPracticeId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding.root.applySystemBarInsets()

        val container = (application as DependencyProvider)
        settingsRepository = container.settingsRepository
        guideProgress = SettingsGuideProgressStore(settingsRepository)
        guideUi = Guides.attach(this, guideCatalog(), guideProgress)
        soundFontRepository = container.soundFontRepository
        harmonicCircleUseCase = container.harmonicCircleUseCase
        guidedProgressionUseCase = container.guidedProgressionUseCase
        harmonicCircleController = HarmonicCircleDialogController(
            activity = this,
            harmonicCircleUseCase = harmonicCircleUseCase,
            configProvider = { config },
            onConfigChange = { updateConfig(it) }
        )
        config = settingsRepository.load().let { loaded ->
            if (loaded.chordPattern != null) {
                loaded.copy(chordPattern = null, chordPatternStartFret = null)
            } else {
                loaded
            }
        }
        val requestedMode = intent.getStringExtra(EXTRA_MODE)?.let { value ->
            ViewMode.values().firstOrNull { it.name == value }
        }
        if (requestedMode != null) {
            val safeMode = if (config.tuning.strings.size < 6 &&
                requestedMode == ViewMode.CHORD
            ) {
                ViewMode.SCALE
            } else {
                requestedMode
            }
            config = config.copy(mode = safeMode)
        }
        audioSession = AudioSession(
            output = GuitarSynth(),
            settings = settingsRepository,
            soundFonts = soundFontRepository,
            guitar = { !isBass() },
            isActive = { !isFinishing && !isDestroyed },
            onLoadFailed = {
                Toast.makeText(
                    this,
                    R.string.sound_load_failed,
                    Toast.LENGTH_SHORT
                ).show()
            }
        )

        chordGuideController = ChordGuideDialogController(
            activity = this,
            configProvider = { config }
        )
        chordPickerDialog = SongChordPickerDialog(
            activity = this,
            useFlatsProvider = { config.useFlats },
            onPreview = { chord -> playChordPreview(chord) },
            allowBass = false
        )
        chordStringDialog = ChordStringSelectionDialog(
            activity = this,
            tuningProvider = { config.tuning },
            useFlatsProvider = { config.useFlats }
        )
        guidedController = GuidedProgressionsDialogController(
            activity = this,
            useCase = guidedProgressionUseCase,
            keyProvider = { config.rootPc },
            useFlatsProvider = { config.useFlats },
            favoritesProvider = { settingsRepository.loadGuidedFavoriteIds() },
            onToggleFavorite = { id -> settingsRepository.toggleGuidedFavorite(id) },
            onPractice = { progression, keyRootPc, loop ->
                startActivity(
                    Intent(this, ImprovisationActivity::class.java).apply {
                        putExtra(ImprovisationActivity.EXTRA_GUIDED_ID, progression.id)
                        putExtra(ImprovisationActivity.EXTRA_GUIDED_KEY, keyRootPc)
                        putExtra(ImprovisationActivity.EXTRA_GUIDED_LOOP, loop)
                    }
                )
            },
            guideProgress = guideProgress
        )

        importSoundFontLauncher = registerForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri != null) importSoundFont(uri)
        }
        soundProfileDialog = SoundProfileDialogController(
            activity = this,
            familyProvider = {
                if (isBass()) SoundFontFamily.BASS else SoundFontFamily.GUITAR
            },
            importedNames = { soundFontRepository.importedNames() },
            onSelect = { audioSession.select(it) },
            onImport = { importSoundFontLauncher.launch(arrayOf("*/*")) }
        )

        val scheduler = HandlerScheduler()
        sequencePlayer = NoteSequencePlayer(scheduler)
        sequencePlayer.listener = object : NoteSequencePlayer.Listener {
            override fun onNoteStep(step: NoteStep, index: Int) {
                audioSession.pluck(step.stringIndex, step.midi)
                binding.fretboard.highlightNote(step.stringIndex, step.fret, reveal = true)
                binding.sequenceButton.text = getString(
                    R.string.sequence_playing_note,
                    Pitch.name(Pitch.pitchClass(step.midi), config.useFlats)
                )
            }

            override fun onFinished() {
                stopSequence()
            }
        }
        strumPlayer = NoteSequencePlayer(scheduler)
        strumPlayer.listener = object : NoteSequencePlayer.Listener {
            override fun onNoteStep(step: NoteStep, index: Int) {
                audioSession.pluck(step.stringIndex, step.midi)
                binding.fretboard.highlightNote(step.stringIndex, step.fret, reveal = false)
            }

            override fun onFinished() = Unit
        }
        chordAudition = ChordAudition(
            silenceNotes = { audioSession.silenceStrings() },
            player = strumPlayer,
            tuning = { config.tuning }
        )

        binding.fretboard.onNotePlayed = { stringIndex, midi ->
            audioSession.pluck(stringIndex, midi)
        }
        binding.fretboard.onPatternSelected = { occurrence ->
            if (config.mode == ViewMode.CHORD) {
                updateConfig(
                    config.copy(
                        chordPattern = occurrence?.number,
                        chordPatternStartFret = occurrence?.startFret
                    )
                )
            } else {
                updateConfig(
                    config.copy(
                        selectedPattern = occurrence?.number,
                        selectedPatternStartFret = occurrence?.startFret
                    )
                )
            }
        }

        binding.rootButton.setOnClickListener {
            if (config.mode == ViewMode.CHORD) {
                showChordPicker()
            } else {
                showRootMenu(it)
            }
        }
        binding.menuButton.setOnClickListener { openLearningMenu() }
        binding.settingsButton.setOnClickListener { showSettingsMenu(it) }
        binding.helpButton.setOnClickListener { replayCurrentGuide() }
        binding.scaleButton.setOnClickListener { showScaleOrChordMenu(it) }
        binding.sequenceButton.setOnClickListener { toggleSequence() }
        binding.strumButton.setOnClickListener {
            if (strumPracticeActive) stopStrumPractice() else strumChord()
        }
        binding.strumButton.setOnLongClickListener {
            showStrumPracticeDialog()
            true
        }
        binding.guideButton.setOnClickListener { chordGuideController.show() }
        binding.stringsButton.setOnClickListener {
            val hintRes = if (config.mode == ViewMode.SCALE) {
                R.string.chord_strings_scale_hint
            } else {
                R.string.chord_strings_hint
            }
            chordStringDialog.show(selectedStrings, hintRes) { selection ->
                selectedStrings = selection
                binding.fretboard.stringSelection = selection
                updateStringsChip()
            }
        }
        binding.colorsButton.setOnClickListener { toggleColors() }
        binding.chordsButton.setOnClickListener { openHarmonicCircle() }
        binding.guidedButton.setOnClickListener { guidedController.show() }
        binding.degreesButton.setOnClickListener {
            updateConfig(config.copy(showDegrees = !config.showDegrees))
        }

        renderConfig()
        registerBackToMenu()
        if (intent.getBooleanExtra(EXTRA_OPEN_GUIDED, false) &&
            config.mode == ViewMode.SCALE
        ) {
            binding.root.post { if (!isFinishing) guidedController.show() }
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_CIRCLE, false)) {
            binding.root.post { if (!isFinishing) openHarmonicModule() }
        }
        startFirstRunGuide(savedInstanceState)
    }

    private fun guideCatalog(): GuideCatalog = GuideCatalog.of(chordsGuide(), scalesGuide())

    private fun chordsGuide(): GuideDefinition = GuideDefinition(
        id = GuideIds.CHORDS,
        steps = listOf(
            GuideStep(
                id = StepId("root"),
                title = getString(R.string.guide_chords_root_title),
                body = getString(R.string.guide_chords_root_body),
                target = viewTarget({ binding.rootButton })
            ),
            GuideStep(
                id = StepId("picker"),
                title = getString(R.string.guide_chords_picker_title),
                body = getString(R.string.guide_chords_picker_body),
                target = viewTarget({ binding.scaleButton })
            ),
            GuideStep(
                id = StepId("strum"),
                title = getString(R.string.guide_chords_strum_title),
                body = getString(R.string.guide_chords_strum_body),
                target = viewTarget({ binding.strumButton })
            ),
            GuideStep(
                id = StepId("strings"),
                title = getString(R.string.guide_chords_strings_title),
                body = getString(R.string.guide_chords_strings_body),
                target = viewTarget({ binding.stringsButton })
            ),
            GuideStep(
                id = StepId("fretboard"),
                title = getString(R.string.guide_chords_fretboard_title),
                body = getString(R.string.guide_chords_fretboard_body),
                target = viewTarget({ binding.fretboard })
            )
        )
    )

    private fun scalesGuide(): GuideDefinition = GuideDefinition(
        id = GuideIds.SCALES,
        steps = listOf(
            GuideStep(
                id = StepId("root"),
                title = getString(R.string.guide_scales_root_title),
                body = getString(R.string.guide_scales_root_body),
                target = viewTarget({ binding.rootButton })
            ),
            GuideStep(
                id = StepId("picker"),
                title = getString(R.string.guide_scales_picker_title),
                body = getString(R.string.guide_scales_picker_body),
                target = viewTarget({ binding.scaleButton })
            ),
            GuideStep(
                id = StepId("sequence"),
                title = getString(R.string.guide_scales_sequence_title),
                body = getString(R.string.guide_scales_sequence_body),
                target = viewTarget({ binding.sequenceButton })
            ),
            GuideStep(
                id = StepId("guided"),
                title = getString(R.string.guide_scales_guided_title),
                body = getString(R.string.guide_scales_guided_body),
                target = viewTarget({ binding.guidedButton })
            ),
            GuideStep(
                id = StepId("fretboard"),
                title = getString(R.string.guide_scales_fretboard_title),
                body = getString(R.string.guide_scales_fretboard_body),
                target = viewTarget({ binding.fretboard })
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
        val openGuided = intent.getBooleanExtra(EXTRA_OPEN_GUIDED, false) &&
            config.mode == ViewMode.SCALE
        if (openGuided) return
        val guideId = if (config.mode == ViewMode.CHORD) GuideIds.CHORDS else GuideIds.SCALES
        guideUi.guides.start(
            guideId,
            GuideLaunchSource.FirstRun,
            GuideLaunchPolicy.OnlyIfUnseen
        )
    }

    private fun replayCurrentGuide() {
        val guideId = if (config.mode == ViewMode.CHORD) GuideIds.CHORDS else GuideIds.SCALES
        guideUi.guides.start(
            guideId,
            GuideLaunchSource.Manual,
            GuideLaunchPolicy.Always
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putGuideSnapshot(guideUi.guides.snapshot())
    }

    private fun registerBackToMenu() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    openLearningMenu()
                }
            }
        )
    }

    private fun openLearningMenu(replayGuides: Boolean = false) {
        stopSequence()
        stopStrum()
        stopStrumPractice()
        if (replayGuides) {
            settingsRepository.clearAllGuides()
        }
        val intent = Intent(this, LearningMenuActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        )
        if (replayGuides) {
            intent.putGuideRequest(GuideRequest(GuideIds.HOME, GuideLaunchSource.Settings))
        }
        startActivity(intent)
        finish()
    }

    override fun onResume() {
        super.onResume()
        audioSession.start()
    }

    override fun onPause() {
        super.onPause()
        stopSequence()
        stopStrum()
        stopStrumPractice()
        audioSession.stop()
    }

    override fun onDestroy() {
        if (::guideUi.isInitialized) guideUi.close()
        super.onDestroy()
        if (::sequencePlayer.isInitialized) sequencePlayer.stop()
        if (::strumPlayer.isInitialized) strumPlayer.stop()
    }

    private fun updateConfig(newConfig: FretboardConfig) {
        stopSequence()
        stopStrum()
        config = newConfig
        renderConfig()
        settingsRepository.save(config)
    }

    private fun renderConfig() {
        audioSession.bassMode = isBass()
        selectedStrings = StringSelection.normalize(selectedStrings, config.tuning.strings.size)
        binding.fretboard.config = config
        binding.fretboard.stringSelection = selectedStrings

        binding.rootButton.text = Pitch.name(config.rootPc, config.useFlats)
        binding.rootButton.contentDescription =
            "Nota raíz ${Pitch.name(config.rootPc, config.useFlats)} " +
                "(${Pitch.solfegeName(config.rootPc, config.useFlats)})"

        binding.titleText.text = when (config.mode) {
            ViewMode.SCALE -> config.scale.name
            ViewMode.CHORD -> chordTitleText()
            ViewMode.FREE -> "Modo libre"
            ViewMode.IMPROV -> "Improvisación"
        }
        binding.subtitleText.text = when (config.mode) {
            ViewMode.SCALE -> "${instrumentLabel(config.tuning.strings.size)} · ${config.scale.formula}"
            ViewMode.CHORD ->
                "${instrumentLabel(config.tuning.strings.size)} · " +
                    "${ChordTheory.displayName(config.rootPc, config.chord, config.useFlats)} · " +
                    chordNotesText()
            ViewMode.FREE -> "${instrumentLabel(config.tuning.strings.size)} · Explora el mástil"
            ViewMode.IMPROV -> "${instrumentLabel(config.tuning.strings.size)} · Progresión"
        }
        val instrumentText = if (isBass()) "bajo" else "guitarra"
        binding.fretboard.contentDescription = when (config.mode) {
            ViewMode.SCALE ->
                "Mástil de $instrumentText. Escala ${config.scale.name} en " +
                    Pitch.name(config.rootPc, config.useFlats)
            ViewMode.CHORD -> buildString {
                append(
                    "Mástil de $instrumentText. Acorde " +
                        "${Pitch.name(config.rootPc, config.useFlats)}" +
                        "${config.chord.symbol} " +
                        "(${ChordTheory.displayName(config.rootPc, config.chord, config.useFlats)})"
                )
                selectedStrings?.let {
                    append(" Cuerdas ${selectedStringNames(it)}.")
                }
            }
            ViewMode.FREE -> "Mástil de $instrumentText. Modo libre"
            ViewMode.IMPROV -> "Mástil de $instrumentText. Improvisación"
        }
        binding.settingsButton.contentDescription = "Ajustes"
        binding.menuButton.contentDescription = getString(R.string.back_to_menu)
        binding.scaleButton.text = when (config.mode) {
            ViewMode.SCALE -> config.scale.name
            ViewMode.CHORD -> getString(R.string.chord_picker_title)
            ViewMode.FREE -> "Sin colores"
            ViewMode.IMPROV -> "Progresión"
        }
        binding.scaleButton.isEnabled = config.mode != ViewMode.FREE
        binding.scaleButton.alpha = if (config.mode == ViewMode.FREE) 0.5f else 1f
        binding.colorsButton.text = getString(R.string.color)
        binding.colorsButton.isSelected = config.colorsEnabled
        binding.colorsButton.contentDescription =
            if (config.colorsEnabled) "Colores activados" else "Colores desactivados"
        binding.scaleButton.contentDescription =
            if (config.mode == ViewMode.CHORD) "Elegir acorde" else "Elegir escala"

        val scaleMode = config.mode == ViewMode.SCALE
        binding.strumButton.visibility =
            if (config.mode == ViewMode.CHORD) View.VISIBLE else View.GONE
        binding.strumButton.contentDescription = "Púa: tocar todas las notas del acorde"
        binding.guideButton.visibility =
            if (config.mode == ViewMode.CHORD) View.VISIBLE else View.GONE
        binding.guideButton.contentDescription = "Abrir la guía del acorde"
        binding.stringsButton.visibility =
            if (config.mode == ViewMode.CHORD || config.mode == ViewMode.SCALE) {
                View.VISIBLE
            } else {
                View.GONE
            }
        updateStringsChip()
        binding.sequenceButton.visibility = if (scaleMode) View.VISIBLE else View.GONE
        binding.chordsButton.visibility = if (scaleMode) View.VISIBLE else View.GONE
        binding.guidedButton.visibility = if (scaleMode) View.VISIBLE else View.GONE
        binding.guidedButton.contentDescription =
            getString(R.string.guided_progressions_description)
        binding.degreesButton.visibility = if (scaleMode) View.VISIBLE else View.GONE
        binding.degreesButton.isSelected = config.showDegrees
        binding.degreesButton.contentDescription =
            if (config.showDegrees) "Ocultar grados de la escala" else "Mostrar grados de la escala"
        if (!sequencePlaying) {
            binding.sequenceButton.text = getString(R.string.sequence)
            binding.sequenceButton.isSelected = false
            binding.sequenceButton.contentDescription = "Reproducir secuencia"
        }
        val circleChords = harmonicCircleUseCase.effective(config)
        binding.chordsButton.text = if (circleChords.isEmpty()) {
            "Acordes"
        } else {
            buildChordsLabel(circleChords)
        }
        binding.chordsButton.isSelected = circleChords.isNotEmpty()
        binding.chordsButton.contentDescription = if (circleChords.isEmpty()) {
            "Añadir círculo armónico de la escala"
        } else {
            "Círculo armónico: " + circleChords.joinToString(" ") { chord ->
                "${Pitch.name(chord.rootPc, config.useFlats)} ${chord.quality.name}"
            }
        }
        audioSession.refresh()
    }

    private fun updateStringsChip() {
        val selection = selectedStrings
        binding.stringsButton.text = if (selection == null) {
            getString(R.string.chord_strings)
        } else {
            getString(R.string.chord_strings_active_chip, selection.size)
        }
        binding.stringsButton.contentDescription = if (selection == null) {
            getString(R.string.chord_strings_description)
        } else {
            getString(
                R.string.chord_strings_selected_description,
                selectedStringNames(selection)
            )
        }
    }

    private fun selectedStringNames(selection: Set<Int>): String =
        selection.sortedDescending().joinToString("·") { index ->
            val string = config.tuning.strings.getOrNull(index) ?: return@joinToString ""
            val note = Pitch.name(Pitch.pitchClass(string.openMidi), config.useFlats)
            if (index == 0) note.lowercase() else note
        }.trim('·')

    private fun chordTitleText(): CharSequence {
        val symbol = Pitch.name(config.rootPc, config.useFlats) + config.chord.symbol
        val solfege = Pitch.solfegeName(config.rootPc, config.useFlats)
        return SpannableStringBuilder(symbol).apply {
            append("  ")
            val start = length
            append(solfege)
            setSpan(
                RelativeSizeSpan(0.62f),
                start,
                length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            setSpan(
                ForegroundColorSpan(getColor(R.color.text_secondary)),
                start,
                length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }

    private fun buildChordsLabel(chords: List<HarmonicChord>): CharSequence {
        val builder = SpannableStringBuilder("Acordes: ")
        chords.forEachIndexed { index, chord ->
            if (index > 0) builder.append(" ")
            val start = builder.length
            builder.append(Pitch.name(chord.rootPc, config.useFlats))
            builder.append(chord.quality.symbol)
            builder.setSpan(
                ForegroundColorSpan(ChordColorProvider.labelColor(chord.rootPc)),
                start,
                builder.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return builder
    }

    private fun chordNotesText(): String {
        val pitchClasses = config.chord.pitchClasses(config.rootPc)
            .sortedBy { ((it - config.rootPc) % 12 + 12) % 12 }
        return pitchClasses.joinToString(" · ") {
            ChordTheory.noteNameForPitchClass(
                config.rootPc,
                config.chord,
                config.useFlats,
                it,
                solfege = false
            )
        }
    }

    private fun showRootMenu(anchor: View) {
        showLabeledMenu(
            anchor,
            (0..11).toList(),
            { pitchClass ->
                val name = Pitch.name(pitchClass, config.useFlats)
                val solfege = Pitch.solfegeName(pitchClass, config.useFlats)
                "$name · $solfege"
            }
        ) { pitchClass ->
            updateConfig(
                config.copy(
                    rootPc = pitchClass,
                    chordPattern = null,
                    chordPatternStartFret = null
                )
            )
        }
    }

    private fun showSettingsMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(Menu.NONE, 0, 0, "Instrumento: ${instrumentLabel(config.tuning.strings.size)}")
        popup.menu.add(Menu.NONE, 1, 1, "Afinación: ${config.tuning.name}")
        popup.menu.add(
            Menu.NONE, 2, 2,
            if (config.useFlats) "Notas: ♭ bemoles" else "Notas: ♯ sostenidos"
        )
        popup.menu.add(
            Menu.NONE,
            3,
            3,
            getString(R.string.sound_profile_value, soundProfileLabel(this, audioSession.profile))
        )
        popup.menu.add(Menu.NONE, 4, 4, getString(R.string.guide_replay_all))
        popup.menu.add(Menu.NONE, 5, 5, getString(R.string.credits_menu))
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                0 -> showInstrumentDialog()
                1 -> anchor.post { showTuningMenu(anchor) }
                2 -> toggleAccidental()
                3 -> soundProfileDialog.show(audioSession.profile)
                4 -> openLearningMenu(replayGuides = true)
                5 -> CreditsDialog.show(this)
            }
            true
        }
        popup.show()
    }

    private fun importSoundFont(uri: Uri) {
        val input = runCatching { contentResolver.openInputStream(uri) }.getOrNull()
        if (input == null) {
            Toast.makeText(this, R.string.sound_import_failed, Toast.LENGTH_SHORT).show()
            return
        }
        soundFontRepository.importFont(displayName(uri), input) { result ->
            if (isFinishing || isDestroyed) return@importFont
            val fileName = result.getOrNull()
            if (fileName != null) {
                audioSession.select(SoundProfile.imported(fileName))
                Toast.makeText(
                    this,
                    getString(R.string.sound_import_success, fileName),
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                val message = result.exceptionOrNull()?.message
                    ?: getString(R.string.sound_import_failed)
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun displayName(uri: Uri): String {
        val name = runCatching {
            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        return name ?: uri.lastPathSegment ?: "sonido.sf2"
    }

    private fun showInstrumentDialog() {
        val options = arrayOf("Guitarra (6 cuerdas)", "Bajo 4 cuerdas", "Bajo 5 cuerdas")
        MaterialAlertDialogBuilder(this)
            .setTitle("Instrumento")
            .setItems(options) { _, which ->
                val tuning = when (which) {
                    0 -> if (config.tuning.strings.size == 6) config.tuning else Tunings.STANDARD
                    1 -> Tunings.BASS_4
                    else -> Tunings.BASS_5
                }
                val mode = if (tuning.strings.size < 6 && config.mode == ViewMode.CHORD) {
                    ViewMode.SCALE
                } else {
                    config.mode
                }
                updateConfig(config.copy(tuning = tuning, mode = mode))
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun isBass(): Boolean = config.tuning.strings.size < 6

    private fun showScaleOrChordMenu(anchor: View) {
        when (config.mode) {
            ViewMode.SCALE -> showScaleDialog()

            ViewMode.CHORD -> showChordPicker()

            ViewMode.FREE, ViewMode.IMPROV -> Unit
        }
    }

    private fun showChordPicker() {
        chordPickerDialog.show(
            title = getString(R.string.chord_picker_title),
            initialRoot = config.rootPc,
            initialQuality = config.chord,
            initialBassPc = null,
            positive = getString(R.string.apply)
        ) { chord ->
            updateConfig(
                config.copy(
                    rootPc = chord.rootPc,
                    chord = chord.quality,
                    chordPattern = null,
                    chordPatternStartFret = null
                )
            )
            binding.root.post {
                if (!isFinishing) chordGuideController.show()
            }
        }
    }

    private fun showScaleDialog() {
        val dialogBinding = DialogScalePickerBinding.inflate(layoutInflater)
        val density = resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()
        var pendingScale = config.scale
        var selectedFamily: ScaleFamily? = null

        val previewStringIndex = SingleStringScale.defaultStringIndex(config.tuning)
        val previewString = config.tuning.strings.getOrNull(previewStringIndex)
            ?: config.tuning.strings.firstOrNull()

        fun refreshPreview() {
            val strip = dialogBinding.scalePickerStrip
            strip.rootPc = config.rootPc
            strip.scale = pendingScale
            previewString?.let { strip.openMidi = it.openMidi }
            strip.useFlats = config.useFlats
            strip.colorsEnabled = config.colorsEnabled
            dialogBinding.scalePickerSubtitle.text = getString(
                R.string.scale_picker_subtitle,
                Pitch.name(config.rootPc, config.useFlats),
                pendingScale.name
            )
            dialogBinding.scalePickerFormula.text = pendingScale.formula
            val labels = previewString?.let { string ->
                SingleStringScale.positions(config.rootPc, pendingScale, string.openMidi)
            }.orEmpty().joinToString(" ") { it.label }
            strip.contentDescription = getString(
                R.string.scale_picker_strip_description,
                pendingScale.name,
                labels
            )
        }

        fun familyLabel(family: ScaleFamily?): String = getString(
            when (family) {
                null -> R.string.scale_family_all
                ScaleFamily.PENTATONIC_BLUES -> R.string.scale_family_pentatonic_blues
                ScaleFamily.MAJOR_MINOR -> R.string.scale_family_major_minor
                ScaleFamily.MODES -> R.string.scale_family_modes
                ScaleFamily.BEBOP_SYMMETRIC -> R.string.scale_family_bebop_symmetric
                ScaleFamily.ALTERED_DERIVED -> R.string.scale_family_altered
                ScaleFamily.EXOTIC -> R.string.scale_family_exotic
            }
        )

        val familyChips = ArrayList<Pair<ScaleFamily?, TextView>>()
        var checkedRadio: RadioButton? = null

        fun renderFamilyChips() {
            for ((family, chip) in familyChips) {
                chip.isSelected = family == selectedFamily
            }
        }

        fun renderScaleList() {
            dialogBinding.scalePickerOptions.removeAllViews()
            checkedRadio = null
            for (scale in ScaleFamilies.scales(selectedFamily)) {
                val radio = RadioButton(this).apply {
                    id = View.generateViewId()
                    text = scale.name
                    textSize = 14f
                    setTextColor(getColor(R.color.text_primary))
                    minHeight = dp(42)
                    isChecked = scale == pendingScale
                    contentDescription = getString(
                        R.string.scale_picker_option_description,
                        scale.name,
                        scale.formula
                    )
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) {
                            pendingScale = scale
                            refreshPreview()
                        }
                    }
                }
                if (scale == pendingScale) checkedRadio = radio
                dialogBinding.scalePickerOptions.addView(
                    radio,
                    RadioGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
            }
            dialogBinding.scalePickerScroll.scrollTo(0, 0)
        }

        val families = listOf<ScaleFamily?>(null) + ScaleFamilies.all
        for (family in families) {
            val chip = TextView(this).apply {
                text = familyLabel(family)
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(6), dp(12), dp(6))
                minHeight = dp(36)
                setTextColor(getColor(R.color.text_primary))
                setBackgroundResource(R.drawable.bg_chip)
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
                setOnClickListener {
                    selectedFamily = family
                    renderFamilyChips()
                    renderScaleList()
                }
            }
            familyChips.add(family to chip)
            dialogBinding.scalePickerFamilyRow.addView(chip)
        }

        refreshPreview()
        renderFamilyChips()
        renderScaleList()

        val dialog = MaterialAlertDialogBuilder(this)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.scale_picker_continue) { _, _ ->
                if (pendingScale != config.scale) {
                    updateConfig(config.copy(scale = pendingScale))
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            val checked = checkedRadio ?: return@setOnShowListener
            dialogBinding.scalePickerScroll.post {
                val target = (checked.top - dialogBinding.scalePickerScroll.height / 3)
                    .coerceAtLeast(0)
                dialogBinding.scalePickerScroll.scrollTo(0, target)
            }
        }
        dialog.show()
    }

    private fun showTuningMenu(anchor: View) {
        val tunings = if (isBass()) Tunings.bassAll else Tunings.guitarAll
        showLabeledMenu(anchor, tunings, { it.name }) { tuning ->
            val mode = if (tuning.strings.size < 6 && config.mode == ViewMode.CHORD) {
                ViewMode.SCALE
            } else {
                config.mode
            }
            updateConfig(config.copy(tuning = tuning, mode = mode))
        }
    }

    private fun openHarmonicCircle() {
        if (!harmonicCircleUseCase.supports(config.scale)) {
            Toast.makeText(
                this,
                "El círculo armónico necesita una escala de 7 notas",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (config.circleDegrees.isEmpty()) {
            updateConfig(config.copy(circleDegrees = (1..7).toSet()))
        }
        harmonicCircleController.show()
    }

    private fun openHarmonicModule() {
        if (!harmonicCircleUseCase.supports(config.scale)) {
            updateConfig(config.copy(scale = Scales.MAJOR))
        }
        if (config.circleDegrees.isEmpty()) {
            updateConfig(config.copy(circleDegrees = (1..7).toSet()))
        }
        harmonicCircleController.show()
    }

    private fun toggleSequence() {
        if (sequencePlaying) stopSequence() else startSequence()
    }

    private fun startSequence() {
        stopSequence()

        val occurrence = if (config.selectedPattern != null) {
            binding.fretboard.currentSequenceOccurrence()
        } else {
            null
        }
        val positions = if (occurrence != null) {
            config.scale.segmentSequence(
                config.rootPc,
                config.tuning,
                occurrence,
                FretboardView.FRET_COUNT
            )
        } else {
            config.scale.octaveSequence(
                config.rootPc,
                config.tuning,
                FretboardView.FRET_COUNT
            ).mapNotNull {
                SequencePositions.freePosition(it, config.tuning, FretboardView.FRET_COUNT)
            }
        }
        if (positions.isEmpty()) return

        sequencePlaying = true
        binding.sequenceButton.text = getString(R.string.stop)
        binding.sequenceButton.isSelected = true
        binding.sequenceButton.contentDescription = "Detener secuencia"

        val steps = positions.map { position ->
            NoteStep(
                stringIndex = position.stringIndex,
                fret = position.fret,
                midi = position.midi(config.tuning)
            )
        }
        sequencePlayer.play(steps, SEQUENCE_STEP_MS)
    }

    private fun stopSequence() {
        sequencePlaying = false
        sequencePlayer.stop()
        if (::binding.isInitialized) {
            binding.sequenceButton.text = getString(R.string.sequence)
            binding.sequenceButton.isSelected = false
            binding.sequenceButton.contentDescription = "Reproducir secuencia"
        }
    }

    private fun strumChord() {
        chordAudition.play(binding.fretboard.currentChordFormationPositions())
    }

    private fun playChordPreview(chord: SongChord) {
        chordAudition.play(chord)
    }

    private fun stopStrum() {
        chordAudition.stop()
    }

    private fun showStrumPracticeDialog() {
        val patterns = StrumPatterns.forMeter(SongMeter.FOUR_FOUR)
        val items = mutableListOf(getString(R.string.song_strum_off))
        items.addAll(patterns.map { it.name })
        val selected = patterns.indexOfFirst { it.id == strumPracticeId } + 1
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.song_strum_title)
            .setSingleChoiceItems(items.toTypedArray(), selected) { dialog, which ->
                dialog.dismiss()
                startStrumPractice(patterns.getOrNull(which - 1))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun startStrumPractice(pattern: StrumPattern?) {
        stopStrumPractice()
        if (pattern == null) return
        strumPracticeId = pattern.id
        strumPracticeActive = true
        val bpm = STRUM_PRACTICE_BPM
        val runnable = object : Runnable {
            override fun run() {
                if (!strumPracticeActive) return
                val chord = SongChord(config.rootPc, config.chord)
                pattern.strokes.forEach { stroke ->
                    val up = when (stroke.direction) {
                        StrumDirection.UP -> true
                        StrumDirection.DOWN -> false
                        else -> return@forEach
                    }
                    strumHandler.postDelayed({
                        if (strumPracticeActive) {
                            chordAudition.playStrum(chord, up)
                        }
                    }, pattern.offsetMs(stroke, bpm))
                }
                strumHandler.postDelayed(this, pattern.barDurationMs(bpm))
            }
        }
        strumLoopRunnable = runnable
        strumHandler.post(runnable)
        Toast.makeText(
            this,
            getString(R.string.strum_practice_started, pattern.name),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun stopStrumPractice() {
        strumPracticeActive = false
        strumLoopRunnable?.let { strumHandler.removeCallbacks(it) }
        strumLoopRunnable = null
        strumPracticeId = null
        chordAudition.stop()
    }

    private fun toggleAccidental() {
        updateConfig(config.copy(useFlats = !config.useFlats))
    }

    private fun toggleColors() {
        updateConfig(config.copy(colorsEnabled = !config.colorsEnabled))
    }

    companion object {
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_OPEN_GUIDED = "extra_open_guided"
        const val EXTRA_OPEN_CIRCLE = "extra_open_circle"

        private const val SEQUENCE_STEP_MS = 230L
        private const val STRUM_PRACTICE_BPM = 90
    }
}





