package apk.mavier.dguitar.presentation.gp

import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import apk.mavier.dguitar.R
import apk.mavier.dguitar.core.audio.GuitarSynth
import apk.mavier.dguitar.databinding.ActivityGpViewerBinding
import apk.mavier.dguitar.domain.di.DependencyProvider
import apk.mavier.dguitar.domain.repository.SettingsRepository
import apk.mavier.dguitar.domain.repository.SoundFontRepository
import apk.mavier.dguitar.gp.GpAudioSink
import apk.mavier.dguitar.gp.GpNote
import apk.mavier.dguitar.gp.GpParseException
import apk.mavier.dguitar.gp.GpPlaybackStatus
import apk.mavier.dguitar.gp.GpScoreParser
import apk.mavier.dguitar.gp.GpSong
import apk.mavier.dguitar.gp.GpTechnique
import apk.mavier.dguitar.gp.GpTrack
import apk.mavier.dguitar.gp.GpTransport
import apk.mavier.dguitar.gp.GpTransportState
import apk.mavier.dguitar.presentation.common.AudioSession
import apk.mavier.dguitar.presentation.common.HandlerScheduler
import apk.mavier.dguitar.presentation.ui.applySystemBarInsets
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Opens Guitar Pro files from the device (SAF), parses them with [GpScoreParser]
 * and drives the interactive vertical [GpFretboardView] together with the
 * two-bar [GpTabStripView] using [GpTransport] and the app's own [AudioSession].
 */
class GpViewerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityGpViewerBinding
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var soundFontRepository: SoundFontRepository
    private lateinit var openFileLauncher: ActivityResultLauncher<Array<String>>
    private lateinit var audioSession: AudioSession

    private val mainHandler = Handler(Looper.getMainLooper())
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val parseExecutor = Executors.newSingleThreadExecutor()
    private val density by lazy { resources.displayMetrics.density }

    private val audioSink = object : GpAudioSink {
        override fun pluck(stringIndex: Int, midi: Int) {
            audioSession.pluck(stringIndex, midi)
        }

        override fun silence() {
            audioSession.silence()
        }
    }

    private var transport: GpTransport? = null
    private var currentSong: GpSong? = null
    private var currentUri: Uri? = null
    private var loadGeneration = 0
    private var currentGuitar = true
    private var lastBarIndex = -1
    private var pausedByLifecycle = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityGpViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding.root.applySystemBarInsets()

        val container = application as DependencyProvider
        settingsRepository = container.settingsRepository
        soundFontRepository = container.soundFontRepository

        audioSession = AudioSession(
            output = GuitarSynth(),
            settings = settingsRepository,
            soundFonts = soundFontRepository,
            guitar = { currentGuitar },
            isActive = { !isFinishing && !isDestroyed },
            onLoadFailed = {
                Toast.makeText(this, R.string.sound_load_failed, Toast.LENGTH_SHORT).show()
            }
        )

        openFileLauncher = registerForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri != null) loadUri(uri)
        }

        binding.backButton.setOnClickListener { finish() }
        binding.gpImportButton.setOnClickListener { launchFilePicker() }
        binding.gpTrackButton.setOnClickListener { showTrackMenu() }
        binding.gpMoreButton.setOnClickListener { showMoreMenu() }
        binding.gpPlayButton.setOnClickListener { onPlayClicked() }
        binding.gpPrevBarButton.setOnClickListener { transport?.skipToPreviousBar() }
        binding.gpNextBarButton.setOnClickListener { transport?.skipToNextBar() }

        binding.gpFretboard.onNoteTap = { note -> handleNoteTap(note) }
        binding.gpFretboard.onFretTap = { stringIndex, fret -> handleFretTap(stringIndex, fret) }
        binding.gpTabStrip.onNoteTap = { note -> handleNoteTap(note) }
        binding.gpTabStrip.onSeekRequested = { timeMs -> transport?.seekTo(timeMs) }

        binding.gpProgressBar.max = PROGRESS_MAX
        binding.gpProgressBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val song = currentSong ?: return
                if (song.durationMs <= 0L) return
                val target = (song.durationMs.toDouble() * progress / PROGRESS_MAX)
                    .toLong()
                    .coerceIn(0L, song.durationMs)
                transport?.seekTo(target)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit

            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finish()
            }
        })

        updateHeader()
        renderTransport(GpTransportState(GpPlaybackStatus.IDLE, 0))
        renderTime(0L, 0L)
        updateBarText(0L)
        updateProgress(0L, 0L)

        val restoredUri = savedInstanceState?.getString(KEY_URI)
        val launchUri = intent?.data
        val target = restoredUri?.let(Uri::parse) ?: launchUri
        if (target != null) {
            loadUri(target)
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
    }

    override fun onResume() {
        super.onResume()
        audioSession.start()
        audioSession.bassMode = !currentGuitar
        if (pausedByLifecycle && transport?.state?.value?.status == GpPlaybackStatus.PAUSED) {
            pausedByLifecycle = false
        }
    }

    override fun onPause() {
        super.onPause()
        val active = transport ?: return
        if (active.state.value.status == GpPlaybackStatus.PLAYING) {
            active.pause()
            pausedByLifecycle = true
        }
        audioSession.stop()
    }

    override fun onDestroy() {
        uiScope.cancel()
        parseExecutor.shutdownNow()
        transport?.release()
        mainHandler.removeCallbacksAndMessages(null)
        audioSession.stop()
        super.onDestroy()
    }

    // ---------------------------------------------------------------------
    // File loading
    // ---------------------------------------------------------------------

    private fun launchFilePicker() {
        openFileLauncher.launch(arrayOf("*/*"))
    }

    private fun loadUri(uri: Uri) {
        val generation = ++loadGeneration
        currentUri = uri
        binding.gpSubtitle.text = getString(R.string.gp_loading)
        parseExecutor.execute {
            val result = runCatching {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw GpParseException(getString(R.string.gp_error_unreadable))
                GpScoreParser.parse(bytes)
            }
            mainHandler.post {
                if (isFinishing || isDestroyed || generation != loadGeneration) return@post
                result.onSuccess { song -> applySong(song) }
                    .onFailure { error ->
                        binding.gpSubtitle.text = getString(R.string.gp_subtitle_empty)
                        val message = (error as? GpParseException)?.message
                            ?: error.message
                            ?: getString(R.string.gp_error_parse)
                        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                    }
            }
        }
    }

    private fun applySong(song: GpSong) {
        transport?.release()
        currentSong = song
        lastBarIndex = -1
        val firstTrack = song.tracks.firstOrNull()
        currentGuitar = (firstTrack?.tuning?.size ?: 6) >= 6
        audioSession.bassMode = !currentGuitar
        audioSession.refresh()

        binding.gpFretboard.setSong(song, 0)
        binding.gpTabStrip.setSong(song, 0)

        val newTransport = GpTransport(
            song = song,
            sink = audioSink,
            scheduler = HandlerScheduler(mainHandler),
            clock = { SystemClock.uptimeMillis() }
        )
        transport = newTransport
        updateHeader()

        uiScope.launch {
            newTransport.state.collectLatest { state -> renderTransport(state) }
        }
        uiScope.launch {
            newTransport.playheadMs.collectLatest { position ->
                binding.gpFretboard.setPlaybackPosition(position)
                binding.gpTabStrip.setPlaybackPosition(position)
                renderTime(position, song.durationMs)
                updateBarText(position)
                updateProgress(position, song.durationMs)
            }
        }
        renderTransport(newTransport.state.value)
        renderTime(0L, song.durationMs)
        updateBarText(0L)
        updateProgress(0L, song.durationMs)
    }

    // ---------------------------------------------------------------------
    // Transport / UI state
    // ---------------------------------------------------------------------

    private fun currentTrack(): GpTrack? = transport?.currentTrack

    private fun handleNoteTap(note: GpNote) {
        transport?.seekTo(note.startMs)
        currentTrack()?.let { track ->
            if (note.stringIndex in track.tuning.indices) {
                audioSession.pluck(note.stringIndex, note.midi)
            }
        }
    }

    private fun handleFretTap(stringIndex: Int, fret: Int) {
        val track = currentTrack() ?: return
        if (stringIndex in track.tuning.indices) {
            audioSession.pluck(stringIndex, track.tuning[stringIndex] + track.capo + fret)
        }
    }

    private fun onPlayClicked() {
        val active = transport
        if (active == null) {
            launchFilePicker()
            return
        }
        if (active.state.value.status == GpPlaybackStatus.PLAYING) {
            active.pause()
            pausedByLifecycle = false
        } else {
            pausedByLifecycle = false
            active.play()
        }
    }

    private fun renderTransport(state: GpTransportState) {
        val playing = state.status == GpPlaybackStatus.PLAYING
        binding.gpFretboard.setPlaying(playing)
        binding.gpTabStrip.setPlaying(playing)
        binding.gpPlayButton.contentDescription = getString(
            if (playing) R.string.gp_pause else R.string.gp_play
        )
        binding.gpPlayButton.setImageResource(
            if (playing) R.drawable.ic_stop else R.drawable.ic_play
        )
        binding.gpPlayButton.alpha = if (playing) 1f else 0.92f
        val track = currentTrack()
        if (track != null) {
            binding.gpTrackButton.text = track.name
            binding.gpTrackButton.isEnabled = (currentSong?.tracks?.size ?: 0) > 1
            binding.gpTrackButton.alpha = if (binding.gpTrackButton.isEnabled) 1f else 0.6f
            if (binding.gpFretboard.trackIndexOrNull() != state.trackIndex) {
                binding.gpFretboard.setTrackIndex(state.trackIndex)
                binding.gpTabStrip.setTrackIndex(state.trackIndex)
            }
        }
    }

    private fun updateHeader() {
        val song = currentSong
        if (song == null) {
            binding.gpTitle.text = getString(R.string.gp_title)
            binding.gpSubtitle.text = getString(R.string.gp_subtitle_empty)
            binding.gpTrackButton.text = getString(R.string.gp_track_default)
            binding.gpTrackButton.isEnabled = false
            binding.gpTrackButton.alpha = 0.6f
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
        binding.gpTrackButton.text = track?.name ?: getString(R.string.gp_track_default)
        binding.gpTrackButton.isEnabled = song.tracks.size > 1
        binding.gpTrackButton.alpha = if (song.tracks.size > 1) 1f else 0.6f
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
        val active = transport ?: return
        val current = active.state.value.speed
        val next = SPEEDS.firstOrNull { it > current + 0.001f } ?: SPEEDS.first()
        active.setSpeed(next)
    }

    private fun showTrackMenu() {
        val song = currentSong ?: return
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
        val active = transport ?: return
        val song = currentSong ?: return
        if (index !in song.tracks.indices) return
        active.selectTrack(index)
        val track = song.tracks[index]
        currentGuitar = track.tuning.size >= 6
        audioSession.bassMode = !currentGuitar
        audioSession.refresh()
        binding.gpFretboard.setTrackIndex(index)
        binding.gpTabStrip.setTrackIndex(index)
        lastBarIndex = -1
        updateHeader()
        updateBarText(0L)
        updateProgress(0L, song.durationMs)
    }

    // ---------------------------------------------------------------------
    // Overflow menu and techniques legend
    // ---------------------------------------------------------------------

    private fun showMoreMenu() {
        val active = transport
        val popup = PopupMenu(this, binding.gpMoreButton)
        val speed = active?.state?.value?.speed ?: 1f
        val speedItem = popup.menu.add(0, MENU_SPEED, 0, getString(R.string.gp_speed_menu, formatSpeed(speed)))
        speedItem.isEnabled = active != null
        popup.menu.add(0, MENU_RESET, 1, getString(R.string.gp_reset_view))
        popup.menu.add(0, MENU_LEGEND, 2, getString(R.string.gp_techniques_title))
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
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
        const val PROGRESS_MAX = 1000
        const val MENU_SPEED = 1
        const val MENU_RESET = 2
        const val MENU_LEGEND = 3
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
