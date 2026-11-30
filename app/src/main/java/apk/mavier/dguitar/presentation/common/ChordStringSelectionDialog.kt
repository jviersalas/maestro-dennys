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
import apk.mavier.dguitar.domain.model.Tuning
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Small dialog for choosing the two or three strings the chord module will use.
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
        val order = active.sorted().toMutableList()

        fun select(index: Int) {
            if (index in active) {
                if (active.size > 2) {
                    active.remove(index)
                    order.remove(index)
                }
            } else {
                if (active.size >= 3) {
                    val oldest = order.firstOrNull()
                    if (oldest != null) {
                        order.removeAt(0)
                        active.remove(oldest)
                    }
                }
                active.add(index)
                order.add(index)
            }
        }

        fun applyPreset(preset: Set<Int>) {
            active = LinkedHashSet(preset.sorted())
            order.clear()
            order.addAll(preset.sorted())
        }

        lateinit var dialog: AlertDialog

        fun render() {
            binding.stringDialogCount.text =
                activity.getString(R.string.chord_strings_active_count, active.size)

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
            listOf(
                R.string.chord_strings_preset_first to SelectedStringChordFinder.FIRST_THREE,
                R.string.chord_strings_preset_low to SelectedStringChordFinder.LOW_THREE,
                R.string.chord_strings_preset_dgb to SelectedStringChordFinder.DGB
            ).forEach { (labelRes, preset) ->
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

            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = active.size in 2..3
        }

        dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.chord_strings_title)
            .setView(binding.root)
            .setPositiveButton(R.string.chord_strings_apply) { _, _ ->
                onApply(active.toSet())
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

    private fun validInitial(initial: Set<Int>?, tuning: Tuning): MutableSet<Int> =
        if (initial != null &&
            initial.size in 2..3 &&
            initial.all { it in tuning.strings.indices }
        ) {
            LinkedHashSet(initial)
        } else {
            LinkedHashSet(SelectedStringChordFinder.FIRST_THREE)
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
