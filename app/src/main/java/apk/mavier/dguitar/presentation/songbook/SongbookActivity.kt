package apk.mavier.dguitar.presentation.songbook

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.WindowCompat
import apk.mavier.dguitar.R
import apk.mavier.dguitar.data.format.SongbookFileCodec
import apk.mavier.dguitar.databinding.ActivitySongbookBinding
import apk.mavier.dguitar.databinding.ItemSongbookEmptyBinding
import apk.mavier.dguitar.databinding.ItemSongbookSongBinding
import apk.mavier.dguitar.domain.di.DependencyProvider
import apk.mavier.dguitar.domain.model.Song
import apk.mavier.dguitar.domain.model.SongMeter
import apk.mavier.dguitar.domain.model.Songbook
import apk.mavier.dguitar.domain.model.SongbookFilter
import apk.mavier.dguitar.domain.model.SongbookFilterMode
import apk.mavier.dguitar.domain.repository.SettingsRepository
import apk.mavier.dguitar.domain.repository.SongbookRepository
import apk.mavier.dguitar.presentation.common.SongMetadataDialog
import apk.mavier.dguitar.presentation.common.instrumentLabel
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
import apk.mavier.dguitar.presentation.learning.LearningMenuActivity
import apk.mavier.dguitar.presentation.ui.applySystemBarInsets
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class SongbookActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySongbookBinding
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var songbookRepository: SongbookRepository
    private lateinit var metadataDialog: SongMetadataDialog
    private lateinit var importLauncher: ActivityResultLauncher<Array<String>>
    private lateinit var guideProgress: SettingsGuideProgressStore
    private lateinit var guideUi: GuideUi

    private val songs = mutableListOf<Song>()
    private var songsLoaded = false
    private var searchQuery = ""
    private var filterMode = SongbookFilterMode.ALL

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySongbookBinding.inflate(layoutInflater)
        setContentView(binding.root)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding.root.applySystemBarInsets()

        val container = (application as DependencyProvider)
        settingsRepository = container.settingsRepository
        guideProgress = SettingsGuideProgressStore(settingsRepository)
        guideUi = Guides.attach(this, guideCatalog(), guideProgress)
        songbookRepository = container.songbookRepository
        metadataDialog = SongMetadataDialog(this)

        importLauncher = registerForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri != null) importSongs(uri)
        }

        binding.backButton.setOnClickListener { openLearningMenu() }
        binding.importButton.setOnClickListener {
            importLauncher.launch(arrayOf("*/*"))
        }
        binding.newSongButton.setOnClickListener { showCreateDialog() }
        binding.helpButton.setOnClickListener { replayGuide() }
        binding.songSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?,
                start: Int,
                count: Int,
                after: Int
            ) = Unit

            override fun onTextChanged(
                s: CharSequence?,
                start: Int,
                before: Int,
                count: Int
            ) = Unit

            override fun afterTextChanged(s: Editable?) {
                searchQuery = s?.toString().orEmpty()
                render()
            }
        })
        registerBackToMenu()
        render()
        startFirstRunGuide(savedInstanceState)
    }

    private fun guideCatalog(): GuideCatalog = GuideCatalog.of(
        GuideDefinition(
            id = GuideIds.SONGBOOK,
            steps = listOf(
                GuideStep(
                    id = StepId("search"),
                    title = getString(R.string.guide_songbook_search_title),
                    body = getString(R.string.guide_songbook_search_body),
                    target = viewTarget({ binding.songSearch })
                ),
                GuideStep(
                    id = StepId("filter"),
                    title = getString(R.string.guide_songbook_filter_title),
                    body = getString(R.string.guide_songbook_filter_body),
                    target = viewTarget({ binding.songFilterRow }, paddingDp = 4f)
                ),
                GuideStep(
                    id = StepId("new"),
                    title = getString(R.string.guide_songbook_new_title),
                    body = getString(R.string.guide_songbook_new_body),
                    target = viewTarget({ binding.newSongButton })
                ),
                GuideStep(
                    id = StepId("list"),
                    title = getString(R.string.guide_songbook_list_title),
                    body = getString(R.string.guide_songbook_list_body),
                    target = viewTarget({ binding.songListScroll }, paddingDp = 4f)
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
            GuideIds.SONGBOOK,
            GuideLaunchSource.FirstRun,
            GuideLaunchPolicy.OnlyIfUnseen
        )
    }

    private fun replayGuide() {
        guideUi.guides.start(
            GuideIds.SONGBOOK,
            GuideLaunchSource.Manual,
            GuideLaunchPolicy.Always
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putGuideSnapshot(guideUi.guides.snapshot())
    }

    override fun onDestroy() {
        if (::guideUi.isInitialized) guideUi.close()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        songsLoaded = false
        render()
    }

    private fun render() {
        val config = settingsRepository.load()
        val instrument = instrumentLabel(config.tuning.strings.size)
        if (!songsLoaded) {
            songs.clear()
            songs.addAll(songbookRepository.loadSongs())
            songsLoaded = true
        }

        binding.songbookSubtitle.text = if (songs.size == 1) {
            getString(R.string.songbook_subtitle_one, instrument)
        } else {
            getString(R.string.songbook_subtitle, instrument, songs.size)
        }

        renderFilters()

        val visible = SongbookFilter.apply(songs, searchQuery, filterMode)
        binding.songList.removeAllViews()
        if (songs.isEmpty()) {
            showEmpty(createAllowed = true)
            return
        }
        if (visible.isEmpty()) {
            showEmpty(createAllowed = false)
            return
        }

        visible.forEach { song ->
            val row = ItemSongbookSongBinding.inflate(
                layoutInflater,
                binding.songList,
                false
            )
            row.songTitle.text = song.title
            row.songMeta.text = songMeta(song)
            row.songChords.text = if (Songbook.totalChords(song) == 0) {
                getString(R.string.song_no_chords)
            } else {
                Songbook.firstChordSummary(
                    song,
                    config.useFlats,
                    transpose = song.transpose
                )
            }
            row.songRowRoot.contentDescription = buildString {
                append(song.title)
                if (song.artist.isNotBlank()) {
                    append(", ")
                    append(song.artist)
                }
                append(", ")
                append(Songbook.partSummary(song))
            }
            row.songRowRoot.setOnClickListener { openSong(song) }
            row.songRowRoot.setOnLongClickListener {
                showSongMenu(row.songRowRoot, song)
                true
            }
            row.favoriteButton.text = getString(
                if (song.favorite) R.string.favorite_on else R.string.favorite_off
            )
            row.favoriteButton.isSelected = song.favorite
            row.favoriteButton.contentDescription = getString(
                if (song.favorite) R.string.favorite_remove else R.string.favorite_add,
                song.title
            )
            row.favoriteButton.setOnClickListener { toggleFavorite(song) }
            binding.songList.addView(row.root)
        }
    }

    private fun renderFilters() {
        binding.songFilterRow.removeAllViews()
        val modes = listOf(
            SongbookFilterMode.ALL to R.string.songbook_filter_all,
            SongbookFilterMode.FAVORITES to R.string.songbook_filter_favorites,
            SongbookFilterMode.RECENT to R.string.songbook_filter_recent
        )
        modes.forEach { (mode, labelRes) ->
            val chip = createFilterChip(getString(labelRes), mode == filterMode)
            chip.setOnClickListener {
                filterMode = mode
                render()
            }
            binding.songFilterRow.addView(chip)
        }
    }

    private fun createFilterChip(text: String, selected: Boolean): TextView =
        TextView(this).apply {
            this.text = text
            setTextColor(getColor(R.color.text_primary))
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(8), dp(14), dp(8))
            minHeight = dp(48)
            background = AppCompatResources.getDrawable(
                this@SongbookActivity,
                R.drawable.bg_chip
            )
            isClickable = true
            isFocusable = true
            isSelected = selected
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) }
        }

    private fun songMeta(song: Song): String = buildString {
        if (song.artist.isNotBlank()) {
            append(song.artist)
            append(" · ")
        }
        append(Songbook.partSummary(song))
        append(" · ")
        append(song.bpm)
        append(" BPM")
        if (song.meter != SongMeter.FOUR_FOUR) {
            append(" · ")
            append(song.meter.label)
        }
        if (song.capo > 0) {
            append(" · ")
            append(getString(R.string.song_capo_value, song.capo))
        }
        if (song.transpose != 0) {
            append(" · ")
            append(
                getString(
                    R.string.song_transpose_chip,
                    if (song.transpose > 0) "+${song.transpose}"
                    else song.transpose.toString()
                )
            )
        }
    }

    private fun showEmpty(createAllowed: Boolean) {
        val empty = ItemSongbookEmptyBinding.inflate(
            layoutInflater,
            binding.songList,
            false
        )
        if (createAllowed) {
            empty.emptyCreateButton.setOnClickListener { showCreateDialog() }
        } else {
            empty.emptyTitle.text = getString(R.string.songbook_no_results_title)
            empty.emptyBody.text = getString(R.string.songbook_no_results_body)
            empty.emptyCreateButton.visibility = View.GONE
        }
        binding.songList.addView(empty.root)
    }

    private fun toggleFavorite(song: Song) {
        val index = songs.indexOfFirst { it.id == song.id }
        if (index < 0) return
        songs[index] = songs[index].copy(favorite = !songs[index].favorite)
        persist()
        render()
    }

    private fun showCreateDialog() {
        metadataDialog.show(
            getString(R.string.new_song_dialog_title),
            initial = null,
            positive = getString(R.string.create)
        ) { title, artist, bpm ->
            val song = Songbook.newSong(title, artist, bpm)
            songs.add(song)
            persist()
            render()
            openSong(song)
        }
    }

    private fun showSongMenu(anchor: android.view.View, song: Song) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 0, 0, R.string.rename)
        popup.menu.add(0, 1, 1, R.string.delete)
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                0 -> showRenameDialog(song)
                1 -> showDeleteDialog(song)
            }
            true
        }
        popup.show()
    }

    private fun showRenameDialog(song: Song) {
        metadataDialog.show(
            getString(R.string.song_rename_title),
            initial = song,
            positive = getString(R.string.save)
        ) { title, artist, bpm ->
            val index = songs.indexOfFirst { it.id == song.id }
            if (index < 0) return@show
            songs[index] = songs[index].copy(
                title = title,
                artist = artist,
                bpm = bpm
            )
            persist()
            render()
        }
    }

    private fun showDeleteDialog(song: Song) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.song_delete_title)
            .setMessage(getString(R.string.song_delete_message, song.title))
            .setPositiveButton(R.string.delete) { _, _ ->
                songs.removeAll { it.id == song.id }
                persist()
                render()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun importSongs(uri: Uri) {
        val raw = runCatching {
            contentResolver.openInputStream(uri)
                ?.bufferedReader()
                ?.use { it.readText() }
        }.getOrNull()
        if (raw.isNullOrBlank()) {
            Toast.makeText(this, R.string.songbook_import_read_error, Toast.LENGTH_SHORT).show()
            return
        }
        if (raw.length > MAX_IMPORT_CHARS) {
            Toast.makeText(this, R.string.songbook_import_error, Toast.LENGTH_SHORT).show()
            return
        }
        val imported = try {
            SongbookFileCodec.decode(raw)
        } catch (_: Exception) {
            Toast.makeText(this, R.string.songbook_import_error, Toast.LENGTH_SHORT).show()
            return
        }
        if (imported.isEmpty()) {
            Toast.makeText(this, R.string.songbook_import_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val existing = songbookRepository.loadSongs()
        songbookRepository.saveSongs(imported + existing)
        songsLoaded = false
        render()
        val message = if (imported.size == 1) {
            getString(R.string.songbook_import_success_one)
        } else {
            getString(R.string.songbook_import_success_many, imported.size)
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun persist() {
        songbookRepository.saveSongs(songs)
    }

    private fun openSong(song: Song) {
        val index = songs.indexOfFirst { it.id == song.id }
        if (index >= 0) {
            songs[index] = songs[index].copy(lastOpenedAt = System.currentTimeMillis())
            persist()
        }
        startActivity(
            Intent(this, SongActivity::class.java).apply {
                putExtra(SongActivity.EXTRA_SONG_ID, song.id)
            }
        )
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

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

    private fun openLearningMenu() {
        startActivity(
            Intent(this, LearningMenuActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        )
        finish()
    }

    private companion object {
        const val MAX_IMPORT_CHARS = 4_000_000
    }
}
