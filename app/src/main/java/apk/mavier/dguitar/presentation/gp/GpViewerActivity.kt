package apk.mavier.dguitar.presentation.gp

import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import apk.mavier.dguitar.R
import apk.mavier.dguitar.databinding.ActivityGpViewerBinding
import apk.mavier.dguitar.domain.di.DependencyProvider
import apk.mavier.dguitar.domain.repository.SoundFontRepository
import apk.mavier.dguitar.gp.GpIntent
import apk.mavier.dguitar.gp.GpNote
import apk.mavier.dguitar.gp.GpPlayback
import apk.mavier.dguitar.gp.GpPlaybackEvent
import apk.mavier.dguitar.gp.GpPlaybackPhase
import apk.mavier.dguitar.gp.GpPlaybackState
import apk.mavier.dguitar.gp.GpSong
import apk.mavier.dguitar.gp.GpTechnique
import apk.mavier.dguitar.gp.GpTrack
import apk.mavier.dguitar.presentation.common.SoundFontCatalog
import apk.mavier.dguitar.presentation.ui.applySystemBarInsets
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Opens Guitar Pro files (SAF), parses them and drives the interactive vertical
 * [GpFretboardView] and two-bar [GpTabStripView] using [GpPlayback]
 * (alphaSynth + SoundFont), so bends, vibrato and slides actually sound.
 */
class GpViewerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityGpViewerBinding
    private lateinit var openFileLauncher: ActivityResultLauncher<Array<String>>
    private lateinit var importFontLauncher: ActivityResultLauncher<Array<String>>
    private lateinit var playback: GpPlayback
    private lateinit var soundFontRepository: SoundFontRepository

    private val mainHandler = Handler(Looper.getMainLooper())
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val density by lazy { resources.displayMetrics.density }

    private var currentSong: GpSong? = null
    private var currentUri: Uri? = null
    private var usingExample = false
    private var lastBarIndex = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityGpViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding.root.applySystemBarInsets()

        soundFontRepository = (application as DependencyProvider).soundFontRepository
        playback = GpPlayback.create(soundFontRepository)

        openFileLauncher = registerForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri != null) loadUri(uri)
        }
        importFontLauncher = registerForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri != null) importSoundFont(uri)
        }

        binding.backButton.setOnClickListener { finish() }
        binding.gpTrackButton.setOnClickListener { showTrackMenu() }
        binding.gpMoreButton.setOnClickListener { showMoreMenu() }
        binding.gpPlayButton.setOnClickListener { onPlayClicked() }
        binding.gpPrevBarButton.setOnClickListener { playback.dispatch(GpIntent.PreviousBar) }
        binding.gpNextBarButton.setOnClickListener { playback.dispatch(GpIntent.NextBar) }
        binding.gpVolumeDownButton.setOnClickListener { adjustVolume(-VOLUME_STEP) }
        binding.gpVolumeUpButton.setOnClickListener { adjustVolume(VOLUME_STEP) }
        binding.gpMuteButton.setOnClickListener { playback.dispatch(GpIntent.ToggleMute) }
        binding.gpInstrumentButton.setOnClickListener { showInstrumentDialog() }

        binding.gpFretboard.onNoteTap = { note -> handleNoteTap(note) }
        binding.gpFretboard.onFretTap = { stringIndex, fret -> handleFretTap(stringIndex, fret) }
        binding.gpTabStrip.onNoteTap = { note -> handleNoteTap(note) }
        binding.gpTabStrip.onSeekRequested = { timeMs -> playback.dispatch(GpIntent.SeekTo(timeMs)) }

        binding.gpProgressBar.max = PROGRESS_MAX
        binding.gpProgressBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val duration = playback.state.value.durationMs
                if (duration <= 0L) return
                val target = (duration.toDouble() * progress / PROGRESS_MAX)
                    .toLong()
                    .coerceIn(0L, duration)
                playback.dispatch(GpIntent.SeekTo(target))
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit

            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finish()
            }
        })

        uiScope.launch {
            playback.state.collectLatest { state -> renderState(state) }
        }
        uiScope.launch {
            playback.events.collectLatest { event -> handleEvent(event) }
        }

        renderState(playback.state.value)

        val restoredUri = savedInstanceState?.getString(KEY_URI)
        val restoredExample = savedInstanceState?.getBoolean(KEY_EXAMPLE) == true
        val launchUri = intent?.data
        val target = restoredUri?.let(Uri::parse) ?: launchUri
        if (target != null) {
            loadUri(target)
        } else if (restoredExample) {
            loadExample()
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.data?.let { loadUri(it) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        currentUri?.let { outState.putString(KEY_URI, it.toString()) }
        if (usingExample) outState.putBoolean(KEY_EXAMPLE, true)
    }

    override fun onResume() {
        super.onResume()
        playback.dispatch(GpIntent.OnForeground)
    }

    override fun onPause() {
        super.onPause()
        playback.dispatch(GpIntent.OnBackground)
    }

    override fun onDestroy() {
        uiScope.cancel()
        playback.close()
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ---------------------------------------------------------------------
    // File loading
    // ---------------------------------------------------------------------

    private fun launchFilePicker() {
        openFileLauncher.launch(arrayOf("*/*"))
    }

    private fun loadUri(uri: Uri) {
        currentUri = uri
        usingExample = false
        binding.gpSubtitle.text = getString(R.string.gp_loading)
        uiScope.launch(Dispatchers.IO) {
            val bytes = runCatching {
                contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes == null) {
                mainHandler.post {
                    binding.gpSubtitle.text = getString(R.string.gp_subtitle_empty)
                    Toast.makeText(this@GpViewerActivity, R.string.gp_error_unreadable, Toast.LENGTH_LONG).show()
                }
            } else {
                playback.dispatch(GpIntent.Open(bytes))
            }
        }
    }

    private fun loadExample() {
        currentUri = null
        usingExample = true
        binding.gpSubtitle.text = getString(R.string.gp_loading)
        uiScope.launch(Dispatchers.IO) {
            val bytes = runCatching { assets.open(EXAMPLE_ASSET).use { it.readBytes() } }.getOrNull()
            if (bytes == null) {
                mainHandler.post {
                    binding.gpSubtitle.text = getString(R.string.gp_subtitle_empty)
                    Toast.makeText(this@GpViewerActivity, R.string.gp_error_parse, Toast.LENGTH_LONG).show()
                }
            } else {
                playback.dispatch(GpIntent.Open(bytes))
            }
        }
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
                playback.dispatch(GpIntent.RefreshInstruments)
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

    private fun handleEvent(event: GpPlaybackEvent) {
        when (event) {
            is GpPlaybackEvent.Error -> {
                binding.gpSubtitle.text = getString(R.string.gp_subtitle_empty)
                Toast.makeText(this, event.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    // ---------------------------------------------------------------------
    // Rendering
    // ---------------------------------------------------------------------

    private fun renderState(state: GpPlaybackState) {
        if (state.phase == GpPlaybackPhase.LOADING) {
            binding.gpSubtitle.text = getString(R.string.gp_loading)
        }
        val song = state.song
        if (song != null) {
            if (song !== currentSong) {
                currentSong = song
                lastBarIndex = -1
                binding.gpFretboard.setSong(song, state.trackIndex)
                binding.gpTabStrip.setSong(song, state.trackIndex)
                updateHeader()
            }
            binding.gpFretboard.setPlaybackPosition(state.positionMs)
            binding.gpTabStrip.setPlaybackPosition(state.positionMs)
            renderTime(state.positionMs, state.durationMs)
            updateBarText(state.positionMs)
            updateProgress(state.positionMs, state.durationMs)
        }
        renderTransport(state)
        renderMixer(state)
    }

    private fun currentTrack(): GpTrack? {
        val state = playback.state.value
        return state.song?.tracks?.getOrNull(state.trackIndex)
    }

    private fun handleNoteTap(note: GpNote) {
        playback.dispatch(GpIntent.SeekTo(note.startMs))
        playback.dispatch(GpIntent.AuditionNote(note))
    }

    private fun handleFretTap(stringIndex: Int, fret: Int) {
        playback.dispatch(GpIntent.AuditionFret(stringIndex, fret))
    }

    private fun onPlayClicked() {
        if (playback.state.value.phase != GpPlaybackPhase.READY) {
            launchFilePicker()
            return
        }
        playback.dispatch(GpIntent.TogglePlay)
    }

    private fun adjustVolume(delta: Int) {
        val current = playback.state.value.masterVolume
        playback.dispatch(GpIntent.SetMasterVolume(current + delta))
    }

    private fun renderTransport(state: GpPlaybackState) {
        val playing = state.isPlaying
        binding.gpFretboard.setPlaying(playing)
        binding.gpTabStrip.setPlaying(playing)
        binding.gpPlayButton.contentDescription = getString(
            if (playing) R.string.gp_pause else R.string.gp_play
        )
        binding.gpPlayButton.setImageResource(
            if (playing) R.drawable.ic_stop else R.drawable.ic_play
        )
        binding.gpPlayButton.alpha = if (playing) 1f else 0.92f
        val song = state.song
        if (song != null) {
            binding.gpTrackButton.text = song.tracks.getOrNull(state.trackIndex)?.name
                ?: getString(R.string.gp_track_default)
            binding.gpTrackButton.isEnabled = song.tracks.size > 1
            binding.gpTrackButton.alpha = if (song.tracks.size > 1) 1f else 0.6f
            if (binding.gpFretboard.trackIndexOrNull() != state.trackIndex) {
                binding.gpFretboard.setTrackIndex(state.trackIndex)
                binding.gpTabStrip.setTrackIndex(state.trackIndex)
            }
        } else {
            binding.gpTrackButton.text = getString(R.string.gp_track_default)
            binding.gpTrackButton.isEnabled = false
            binding.gpTrackButton.alpha = 0.6f
        }
    }

    private fun renderMixer(state: GpPlaybackState) {
        binding.gpMuteButton.text = getString(
            if (state.muted) R.string.gp_mute_symbol else R.string.gp_sound_symbol
        )
        binding.gpMuteButton.contentDescription = getString(
            if (state.muted) R.string.gp_unmute else R.string.gp_mute
        )
        binding.gpMuteButton.alpha = if (state.muted) 1f else 0.6f
        binding.gpVolumeDownButton.isEnabled = state.masterVolume > 0
        binding.gpVolumeDownButton.alpha = if (state.masterVolume > 0) 1f else 0.6f
        binding.gpVolumeUpButton.isEnabled = state.masterVolume < 100
        binding.gpVolumeUpButton.alpha = if (state.masterVolume < 100) 1f else 0.6f
        val instrument = state.instruments[state.trackIndex]
        binding.gpInstrumentButton.text = instrument?.label ?: getString(R.string.gp_instrument_default)
        binding.gpInstrumentButton.isEnabled = state.catalog.isNotEmpty()
        binding.gpInstrumentButton.alpha = if (state.catalog.isNotEmpty()) 1f else 0.6f
    }

    private fun updateHeader() {
        val song = currentSong
        if (song == null) {
            binding.gpTitle.text = getString(R.string.gp_title)
            binding.gpSubtitle.text = getString(R.string.gp_subtitle_empty)
            return
        }
        val track = currentTrack()
        binding.gpTitle.text = song.title
        val parts = ArrayList<String>()
        if (song.artist.isNotBlank()) parts.add(song.artist)
        if (song.album.isNotBlank()) parts.add(song.album)
        parts.add(getString(R.string.gp_bpm_value, song.tempo))
        if (track != null) {
            parts.add(track.tuningName)
            if (track.capo > 0) parts.add(getString(R.string.gp_capo_value, track.capo))
        }
        binding.gpSubtitle.text = parts.joinToString(" · ")
    }

    private fun renderTime(positionMs: Long, durationMs: Long) {
        binding.gpTimeText.text = getString(
            R.string.gp_time_value,
            formatTime(positionMs),
            formatTime(durationMs)
        )
    }

    private fun updateProgress(positionMs: Long, durationMs: Long) {
        val progress = if (durationMs > 0L) {
            ((positionMs.toDouble() / durationMs) * PROGRESS_MAX)
                .roundToInt()
                .coerceIn(0, PROGRESS_MAX)
        } else {
            0
        }
        if (binding.gpProgressBar.progress != progress) {
            binding.gpProgressBar.progress = progress
        }
    }

    private fun updateBarText(positionMs: Long) {
        val song = currentSong
        if (song == null || song.bars.isEmpty()) {
            binding.gpBarText.text = getString(R.string.gp_bar_placeholder)
            lastBarIndex = -1
            return
        }
        val index = song.barIndexAt(positionMs).coerceIn(0, song.bars.lastIndex)
        if (index == lastBarIndex) return
        lastBarIndex = index
        val bar = song.bars[index]
        binding.gpBarText.text = if (!bar.section.isNullOrBlank()) {
            getString(R.string.gp_bar_section_value, bar.number, song.bars.size.coerceAtLeast(bar.number))
        } else {
            getString(R.string.gp_bar_value, bar.number)
        }
    }

    private fun formatTime(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%d:%02d", minutes, seconds)
    }

    private fun formatSpeed(speed: Float): String {
        val value = kotlin.math.round(speed * 100f) / 100f
        return if (value == value.toInt().toFloat()) {
            "${value.toInt()}x"
        } else {
            String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.') + "x"
        }
    }

    private fun cycleSpeed() {
        val current = playback.state.value.speed
        val next = SPEEDS.firstOrNull { it > current + 0.001f } ?: SPEEDS.first()
        playback.dispatch(GpIntent.SetSpeed(next))
    }

    private fun showTrackMenu() {
        val song = playback.state.value.song ?: return
        if (song.tracks.size <= 1) return
        val popup = PopupMenu(this, binding.gpTrackButton)
        song.tracks.forEachIndexed { index, track ->
            popup.menu.add(0, index, index, track.name)
        }
        popup.setOnMenuItemClickListener { item ->
            selectTrack(item.itemId)
            true
        }
        popup.show()
    }

    private fun selectTrack(index: Int) {
        val song = playback.state.value.song ?: return
        if (index !in song.tracks.indices) return
        playback.dispatch(GpIntent.SelectTrack(index))
        lastBarIndex = -1
        updateHeader()
    }

    private fun showInstrumentDialog() {
        val state = playback.state.value
        val song = state.song ?: return
        val trackIndex = state.trackIndex
        val current = state.instruments[trackIndex]
        val catalog = state.catalog
        if (catalog.isEmpty()) {
            Toast.makeText(this, R.string.gp_instrument_empty, Toast.LENGTH_SHORT).show()
            return
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(8f), dp(20f), dp(4f))
        }
        val scroll = ScrollView(this).apply { addView(container) }

        var dialog: androidx.appcompat.app.AlertDialog? = null
        for ((fontKey, instruments) in catalog.groupBy { it.fontKey }) {
            container.addView(
                TextView(this).apply {
                    text = fontLabel(fontKey)
                    textSize = 13f
                    setTextColor(getColor(R.color.text_secondary))
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    setPadding(0, dp(10f), 0, dp(4f))
                    includeFontPadding = false
                }
            )
            for (instrument in instruments) {
                val selected = instrument == current
                container.addView(
                    TextView(this).apply {
                        text = if (selected) "✓ ${instrument.label}" else instrument.label
                        textSize = 16f
                        setTextColor(getColor(R.color.text_primary))
                        typeface = if (selected) android.graphics.Typeface.DEFAULT_BOLD
                        else android.graphics.Typeface.DEFAULT
                        setPadding(dp(4f), dp(10f), dp(4f), dp(10f))
                        includeFontPadding = false
                        setOnClickListener {
                            playback.dispatch(GpIntent.SelectInstrument(trackIndex, instrument))
                            dialog?.dismiss()
                        }
                    }
                )
            }
        }

        dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.gp_instrument_title)
            .setView(scroll)
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun fontLabel(fontKey: String): String = when {
        fontKey == SoundFontCatalog.guitarAcoustic.assetPath ->
            getString(SoundFontCatalog.guitarAcoustic.labelRes)
        fontKey == SoundFontCatalog.bassYr.assetPath ->
            getString(SoundFontCatalog.bassYr.labelRes)
        fontKey.startsWith("imported:") -> fontKey.removePrefix("imported:")
        else -> fontKey
    }

    // ---------------------------------------------------------------------
    // Overflow menu and techniques legend
    // ---------------------------------------------------------------------

    private fun showMoreMenu() {
        val state = playback.state.value
        val popup = PopupMenu(this, binding.gpMoreButton)
        popup.menu.add(0, MENU_OPEN, 0, getString(R.string.gp_open_file))
        val speedItem = popup.menu.add(0, MENU_SPEED, 1, getString(R.string.gp_speed_menu, formatSpeed(state.speed)))
        speedItem.isEnabled = state.song != null
        popup.menu.add(0, MENU_RESET, 2, getString(R.string.gp_reset_view))
        popup.menu.add(0, MENU_LEGEND, 3, getString(R.string.gp_techniques_title))
        popup.menu.add(0, MENU_IMPORT_FONT, 4, getString(R.string.sound_import))
        popup.menu.add(0, MENU_EXAMPLE, 5, getString(R.string.gp_example_menu))
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_OPEN -> {
                    launchFilePicker()
                    true
                }
                MENU_SPEED -> {
                    cycleSpeed()
                    true
                }
                MENU_RESET -> {
                    binding.gpFretboard.resetViewport()
                    true
                }
                MENU_LEGEND -> {
                    showLegendDialog()
                    true
                }
                MENU_IMPORT_FONT -> {
                    importFontLauncher.launch(arrayOf("*/*"))
                    true
                }
                MENU_EXAMPLE -> {
                    loadExample()
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun showLegendDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(8f), dp(20f), dp(4f))
        }
        for (technique in LEGEND_TECHNIQUES) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(GpTechniquePalette.color(technique))
                }
            }
            row.addView(
                dot,
                LinearLayout.LayoutParams(dp(11f), dp(11f)).apply { marginEnd = dp(10f) }
            )
            val glyph = GpTechniquePalette.glyph(technique)
            val label = TextView(this).apply {
                text = if (glyph.isEmpty()) technique.label else "${technique.label}  $glyph"
                textSize = 14f
                setTextColor(getColor(R.color.text_primary))
                includeFontPadding = false
            }
            row.addView(label)
            container.addView(
                row,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10f) }
            )
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.gp_techniques_title)
            .setView(container)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun dp(value: Float): Int = (value * density + 0.5f).toInt()

    private companion object {
        const val KEY_URI = "gp_uri"
        const val KEY_EXAMPLE = "gp_example"
        const val EXAMPLE_ASSET = "gp/stairway_to_heaven.gp"
        const val PROGRESS_MAX = 1000
        const val VOLUME_STEP = 10
        const val MENU_SPEED = 1
        const val MENU_RESET = 2
        const val MENU_LEGEND = 3
        const val MENU_IMPORT_FONT = 4
        const val MENU_EXAMPLE = 5
        const val MENU_OPEN = 6
        val SPEEDS = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f)
        val LEGEND_TECHNIQUES = listOf(
            GpTechnique.NORMAL,
            GpTechnique.HAMMER_ON,
            GpTechnique.PULL_OFF,
            GpTechnique.SLIDE,
            GpTechnique.BEND,
            GpTechnique.HARMONIC,
            GpTechnique.VIBRATO,
            GpTechnique.PALM_MUTE,
            GpTechnique.TAP,
            GpTechnique.MUTED
        )
    }
}
