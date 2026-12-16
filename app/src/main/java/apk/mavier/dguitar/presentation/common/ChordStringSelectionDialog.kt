package apk.mavier.dguitar.presentation.common

import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import apk.mavier.dguitar.R
import apk.mavier.dguitar.databinding.DialogChordStringsBinding
import apk.mavier.dguitar.domain.model.Pitch
import apk.mavier.dguitar.domain.model.SelectedStringChordFinder
import apk.mavier.dguitar.domain.model.StringSelection
import apk.mavier.dguitar.domain.model.Tuning
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Small dialog for choosing any number of fretboard strings (from one to all).
 * It owns only the selection state; the caller decides how to render it.
 */
class ChordStringSelectionDialog(
    private val activity: AppCompatActivity,
    private val tuningProvider: () -> Tuning,
    private val useFlatsProvider: () -> Boolean
) {

    fun show(
        initial: Set<Int>?,
        @StringRes hintRes: Int = R.string.chord_strings_hint,
        onApply: (Set<Int>?) -> Unit
    ) {
        val tuning = tuningProvider()
        val useFlats = useFlatsProvider()
        val binding = DialogChordStringsBinding.inflate(activity.layoutInflater)
        binding.stringDialogHint.setText(hintRes)

        var active = validInitial(initial, tuning)

        fun select(index: Int) {
            if (index in active) {
                active.remove(index)
            } else {
                active.add(index)
            }
        }

        fun applyPreset(preset: Set<Int>) {
            active = LinkedHashSet(preset.sorted())
        }

        lateinit var dialog: AlertDialog

        fun render() {
            binding.stringDialogCount.text = activity.getString(
                R.string.chord_strings_active_count,
                active.size,
                tuning.strings.size
            )

            binding.stringGrid.removeAllViews()
            (tuning.strings.size - 1 downTo 0).toList().chunked(3).forEach { rowItems ->
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
                rowItems.forEach { index ->
                    val selected = index in active
                    val chip = createStringChip(
                        label = stringLabel(index, tuning, useFlats),
                        selected = selected
                    ).apply {
                        contentDescription = activity.getString(
                            R.string.chord_strings_string_description,
                            index + 1,
                            Pitch.name(
                                Pitch.pitchClass(tuning.strings[index].openMidi),
                                useFlats
                            ),
                            activity.getString(
                                if (selected) R.string.chord_strings_active
                                else R.string.chord_strings_inactive
                            )
                        )
                        setOnClickListener {
                            select(index)
                            render()
                        }
                    }
                    row.addView(
                        chip,
                        LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                            marginStart = dp(3)
                            marginEnd = dp(3)
                            bottomMargin = dp(4)
                        }
                    )
                }
                repeat(3 - rowItems.size) {
                    row.addView(
                        android.view.View(activity),
                        LinearLayout.LayoutParams(0, 1, 1f)
                    )
                }
                binding.stringGrid.addView(row)
            }

            binding.stringPresetRow.removeAllViews()
            val allStrings = tuning.strings.indices.toSet()
            listOf(
                R.string.chord_strings_preset_all to allStrings,
                R.string.chord_strings_preset_first to SelectedStringChordFinder.FIRST_THREE,
                R.string.chord_strings_preset_low to SelectedStringChordFinder.LOW_THREE,
                R.string.chord_strings_preset_dgb to SelectedStringChordFinder.DGB
            ).forEach { (labelRes, preset) ->
                if (!preset.all { it in tuning.strings.indices }) return@forEach
                val selected = active == preset
                val chip = createPresetChip(activity.getString(labelRes), selected).apply {
                    setOnClickListener {
                        applyPreset(preset)
                        render()
                    }
                }
                binding.stringPresetRow.addView(
                    chip,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        dp(38)
                    ).apply {
                        marginEnd = dp(6)
                    }
                )
            }

            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = active.isNotEmpty()
        }

        dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.chord_strings_title)
            .setView(binding.root)
            .setPositiveButton(R.string.chord_strings_apply) { _, _ ->
                onApply(StringSelection.normalize(active.toSet(), tuning.strings.size))
            }
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.chord_strings_clear) { _, _ ->
                onApply(null)
            }
            .create()
        dialog.setOnShowListener { render() }
        dialog.show()
        render()
    }

    private fun validInitial(initial: Set<Int>?, tuning: Tuning): MutableSet<Int> {
        val all = tuning.strings.indices.toSet()
        if (initial == null) return LinkedHashSet(all)
        val valid = initial.filter { it in all }.toSet()
        return if (valid.isEmpty() || valid.size >= all.size) {
            LinkedHashSet(all)
        } else {
            LinkedHashSet(valid)
        }
    }

    private fun stringLabel(index: Int, tuning: Tuning, useFlats: Boolean): String {
        val note = Pitch.name(
            Pitch.pitchClass(tuning.strings[index].openMidi),
            useFlats
        )
        val number = index + 1
        return if (index == 0) "${note.lowercase()}$number" else "$note$number"
    }

    private fun createStringChip(label: String, selected: Boolean): TextView =
        TextView(activity).apply {
            text = label
            textSize = 13f
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            isSelected = selected
            setTextColor(
                activity.getColor(
                    if (selected) R.color.text_primary else R.color.text_muted
                )
            )
            setBackgroundResource(R.drawable.bg_picker_chip)
            isClickable = true
            isFocusable = true
            minHeight = dp(44)
            setPadding(dp(6), 0, dp(6), 0)
        }

    private fun createPresetChip(label: String, selected: Boolean): TextView =
        TextView(activity).apply {
            text = label
            textSize = 11f
            gravity = Gravity.CENTER
            maxLines = 1
            isSelected = selected
            setTextColor(
                activity.getColor(
                    if (selected) R.color.text_primary else R.color.text_secondary
                )
            )
            setBackgroundResource(R.drawable.bg_picker_chip)
            isClickable = true
            isFocusable = true
            minHeight = dp(38)
            setPadding(dp(10), 0, dp(10), 0)
        }

    private fun dp(value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt()
}
