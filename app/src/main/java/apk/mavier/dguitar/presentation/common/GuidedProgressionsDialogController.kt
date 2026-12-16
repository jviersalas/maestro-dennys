package apk.mavier.dguitar.presentation.common

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import apk.mavier.dguitar.R
import apk.mavier.dguitar.databinding.DialogGuidedProgressionsBinding
import apk.mavier.dguitar.databinding.ItemGuidedProgressionBinding
import apk.mavier.dguitar.domain.model.GuidedProgression
import apk.mavier.dguitar.domain.model.Pitch
import apk.mavier.dguitar.domain.usecase.BuildGuidedProgressionUseCase
import apk.mavier.dguitar.presentation.guide.GuideCatalog
import apk.mavier.dguitar.presentation.guide.GuideDefinition
import apk.mavier.dguitar.presentation.guide.GuideIds
import apk.mavier.dguitar.presentation.guide.GuideLaunchPolicy
import apk.mavier.dguitar.presentation.guide.GuideLaunchSource
import apk.mavier.dguitar.presentation.guide.GuideProgressStore
import apk.mavier.dguitar.presentation.guide.GuideStep
import apk.mavier.dguitar.presentation.guide.StepId
import apk.mavier.dguitar.presentation.guide.android.GuideUi
import apk.mavier.dguitar.presentation.guide.android.Guides
import apk.mavier.dguitar.presentation.guide.android.viewTarget
import apk.mavier.dguitar.presentation.theme.ChordColorProvider

class GuidedProgressionsDialogController(
    private val activity: AppCompatActivity,
    private val useCase: BuildGuidedProgressionUseCase,
    private val keyProvider: () -> Int,
    private val useFlatsProvider: () -> Boolean,
    private val favoritesProvider: () -> Set<String>,
    private val onToggleFavorite: (String) -> Boolean,
    private val onPractice: (GuidedProgression, Int, Boolean) -> Unit,
    private val guideProgress: GuideProgressStore
) {

    private var loopRequested = false
    private var selectedStyle: String? = null
    private var showFavoritesOnly = false
    private var favoritesChip: TextView? = null
    private var guideUi: GuideUi? = null

    fun show() {
        val dialogBinding = DialogGuidedProgressionsBinding.inflate(activity.layoutInflater)
        var keyRootPc = normalize(keyProvider())
        val dialog = MaterialAlertDialogBuilder(activity)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.close, null)
            .setOnDismissListener {
                guideUi?.close()
                guideUi = null
            }
            .create()

        dialogBinding.guidedLoopSwitch.isChecked = loopRequested
        dialogBinding.guidedLoopSwitch.contentDescription =
            activity.getString(R.string.guided_loop_description)
        dialogBinding.guidedLoopSwitch.setOnCheckedChangeListener { _, checked ->
            loopRequested = checked
        }

        val chips = ArrayList<TextView>(12)
        for (pitchClass in 0..11) {
            val chip = createKeyChip()
            chip.setOnClickListener {
                keyRootPc = pitchClass
                render(dialogBinding, keyRootPc, chips, emptyList(), dialog)
            }
            chips.add(chip)
            dialogBinding.guidedKeyRow.addView(chip)
        }

        val allProgressions = useCase.all()
        val styleChips = ArrayList<Pair<String?, TextView>>()
        val styles = listOf<String?>(null) + GROUP_ORDER.filter { group ->
            allProgressions.any { styleGroup(it) == group }
        }
        for (style in styles) {
            val chip = createKeyChip()
            val label = style ?: activity.getString(R.string.guided_all_styles)
            chip.text = label
            chip.contentDescription = activity.getString(
                R.string.guided_style_description,
                label
            )
            chip.setOnClickListener {
                selectedStyle = style
                render(dialogBinding, keyRootPc, chips, styleChips, dialog)
            }
            styleChips.add(style to chip)
            dialogBinding.guidedStyleRow.addView(chip)
        }

        val favorites = createKeyChip()
        favorites.text = activity.getString(R.string.guided_favorites)
        favorites.contentDescription = activity.getString(R.string.guided_favorites)
        favorites.setOnClickListener {
            showFavoritesOnly = !showFavoritesOnly
            render(dialogBinding, keyRootPc, chips, styleChips, dialog)
        }
        favoritesChip = favorites
        dialogBinding.guidedStyleRow.addView(favorites)

        render(dialogBinding, keyRootPc, chips, styleChips, dialog)
        dialog.show()
        attachGuide(dialog, dialogBinding)
    }

    private fun attachGuide(
        dialog: AlertDialog,
        dialogBinding: DialogGuidedProgressionsBinding
    ) {
        val catalog = GuideCatalog.of(
            GuideDefinition(
                id = GuideIds.GUIDED_PROGRESSIONS,
                steps = listOf(
                    GuideStep(
                        id = StepId("key"),
                        title = activity.getString(R.string.guide_guided_key_title),
                        body = activity.getString(R.string.guide_guided_key_body),
                        target = viewTarget({ dialogBinding.guidedKeyRow }, paddingDp = 4f)
                    ),
                    GuideStep(
                        id = StepId("style"),
                        title = activity.getString(R.string.guide_guided_style_title),
                        body = activity.getString(R.string.guide_guided_style_body),
                        target = viewTarget({ dialogBinding.guidedStyleRow }, paddingDp = 4f)
                    ),
                    GuideStep(
                        id = StepId("loop"),
                        title = activity.getString(R.string.guide_guided_loop_title),
                        body = activity.getString(R.string.guide_guided_loop_body),
                        target = viewTarget({ dialogBinding.guidedLoopSwitch }, paddingDp = 4f)
                    ),
                    GuideStep(
                        id = StepId("practice"),
                        title = activity.getString(R.string.guide_guided_practice_title),
                        body = activity.getString(R.string.guide_guided_practice_body),
                        target = viewTarget({ dialogBinding.guidedList }, paddingDp = 4f)
                    )
                )
            )
        )
        val ui = Guides.attach(dialog, catalog, guideProgress)
        guideUi = ui
        ui.guides.start(
            GuideIds.GUIDED_PROGRESSIONS,
            GuideLaunchSource.FirstRun,
            GuideLaunchPolicy.OnlyIfUnseen
        )
    }

    private fun render(
        dialogBinding: DialogGuidedProgressionsBinding,
        keyRootPc: Int,
        chips: List<TextView>,
        styleChips: List<Pair<String?, TextView>>,
        dialog: AlertDialog
    ) {
        val useFlats = useFlatsProvider()
        val favorites = favoritesProvider()
        val allProgressions = useCase.all()
        val progressions = allProgressions
            .filter { selectedStyle == null || styleGroup(it) == selectedStyle }
            .filter { !showFavoritesOnly || it.id in favorites }
        favoritesChip?.isSelected = showFavoritesOnly
        dialogBinding.guidedSubtitle.text = activity.getString(
            R.string.guided_subtitle_value,
            Pitch.name(keyRootPc, useFlats),
            progressions.size
        )

        chips.forEachIndexed { pitchClass, chip ->
            val label = Pitch.name(pitchClass, useFlats)
            chip.text = label
            chip.isSelected = pitchClass == keyRootPc
            chip.contentDescription = activity.getString(
                R.string.guided_key_description,
                label
            )
        }

        styleChips.forEach { (style, chip) ->
            chip.isSelected = style == selectedStyle
        }

        dialogBinding.guidedList.removeAllViews()
        val grouped = progressions.groupBy(::styleGroup)
        val orderedGroups = mutableListOf<Pair<String, List<GuidedProgression>>>()
        GROUP_ORDER.forEach { group ->
            grouped[group]?.let { orderedGroups.add(group to it) }
        }
        grouped.forEach { (group, items) ->
            if (group !in GROUP_ORDER) orderedGroups.add(group to items)
        }

        for ((group, items) in orderedGroups) {
            addGroupHeader(dialogBinding, group, items.size)
            for (progression in items) {
                val row = ItemGuidedProgressionBinding.inflate(
                    activity.layoutInflater,
                    dialogBinding.guidedList,
                    false
                )
                row.guidedName.text = progression.name
                val barsLabel = activity.getString(R.string.bars_count, progression.totalBars)
                row.guidedDegrees.text = "${progression.degrees} · $barsLabel"
                row.guidedChords.text = chordsText(progression, keyRootPc, useFlats)
                row.guidedScale.text = activity.getString(
                    R.string.suggested_scale,
                    progression.scaleLabel(keyRootPc, useFlats)
                )
                val favorite = progression.id in favorites
                row.guidedFavorite.text = activity.getString(
                    if (favorite) R.string.favorite_on else R.string.favorite_off
                )
                row.guidedFavorite.isSelected = favorite
                row.guidedFavorite.contentDescription = activity.getString(
                    if (favorite) R.string.favorite_remove else R.string.favorite_add,
                    progression.name
                )
                row.guidedFavorite.setOnClickListener {
                    onToggleFavorite(progression.id)
                    render(dialogBinding, keyRootPc, chips, styleChips, dialog)
                }
                row.practiceButton.contentDescription = activity.getString(
                    R.string.guided_practice_description,
                    progression.name,
                    Pitch.name(keyRootPc, useFlats)
                )
                row.practiceButton.setOnClickListener {
                    onPractice(progression, keyRootPc, loopRequested)
                    dialog.dismiss()
                }
                dialogBinding.guidedList.addView(row.root)
            }
        }

        if (progressions.isEmpty()) {
            dialogBinding.guidedList.addView(
                TextView(activity).apply {
                    text = activity.getString(R.string.guided_favorites_empty)
                    setTextColor(ContextCompat.getColor(activity, R.color.text_muted))
                    textSize = 12f
                    setPadding(0, dp(12), 0, dp(4))
                }
            )
        }
    }

    private fun addGroupHeader(
        dialogBinding: DialogGuidedProgressionsBinding,
        group: String,
        count: Int
    ) {
        val header = TextView(activity).apply {
            text = activity.getString(R.string.guided_group_header, group, count)
            setTextColor(ContextCompat.getColor(activity, R.color.accent))
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(16), 0, dp(4))
        }
        dialogBinding.guidedList.addView(header)
    }

    private fun styleGroup(progression: GuidedProgression): String =
        when (progression.category) {
            "Rock" -> "Rock"
            "Pop", "Balada" -> "Pop"
            "Blues" -> "Blues"
            "Jazz", "Jazz menor" -> "Jazz"
            "Funk" -> "Funk / Soul / R&B"
            "Metal" -> "Metal"
            "Latino", "Andaluza" -> "Flamenco / Latino / Folclore"
            else -> "Otras"
        }

    private fun chordsText(
        progression: GuidedProgression,
        keyRootPc: Int,
        useFlats: Boolean
    ): CharSequence {
        val builder = SpannableStringBuilder()
        progression.chords.forEachIndexed { index, chord ->
            if (index > 0) builder.append("  ")
            val rootPc = normalize(keyRootPc + chord.offset)
            val start = builder.length
            builder.append(Pitch.name(rootPc, useFlats))
            builder.append(chord.quality.symbol)
            if (chord.bars > 1) {
                builder.append("×")
                builder.append(chord.bars.toString())
            }
            builder.setSpan(
                ForegroundColorSpan(ChordColorProvider.labelColor(rootPc)),
                start,
                builder.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return builder
    }

    private fun createKeyChip(): TextView = TextView(activity).apply {
        setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
        textSize = 13f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(8), dp(14), dp(8))
        minWidth = dp(48)
        minHeight = dp(48)
        background = AppCompatResources.getDrawable(activity, R.drawable.bg_chip)
        isClickable = true
        isFocusable = true
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(6) }
    }

    private fun normalize(value: Int): Int = ((value % 12) + 12) % 12

    private fun dp(value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt()

    private companion object {
        val GROUP_ORDER = listOf(
            "Rock",
            "Pop",
            "Blues",
            "Jazz",
            "Funk / Soul / R&B",
            "Metal",
            "Flamenco / Latino / Folclore",
            "Otras"
        )
    }
}
