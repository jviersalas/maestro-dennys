package apk.mavier.dguitar.presentation.common

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.LayoutInflater
import android.widget.LinearLayout
import apk.mavier.dguitar.R
import apk.mavier.dguitar.databinding.DialogCreditsBinding
import apk.mavier.dguitar.databinding.ItemCreditPersonBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Adapter that renders [CreditsCatalog] in a dialog. Callers only cross
 * [show]; the content and its ordering live in the catalog.
 */
object CreditsDialog {
    fun show(context: Context) {
        val content = CreditsCatalog.content()
        val binding = DialogCreditsBinding.inflate(LayoutInflater.from(context))
        binding.creditsHonoreeName.text = content.honoreeName
        binding.creditsHonoreeDates.text = content.honoreeDates
        binding.creditsHonoreeBio.text = content.honoreeBio
        binding.creditsDedication.text = content.dedication

        content.quotes.firstOrNull()?.let { quote ->
            binding.creditsQuote.text = "“${quote.text}”"
            binding.creditsQuoteAuthor.text = "— ${quote.author}"
        }

        if (content.family.isEmpty()) {
            binding.creditsFamilyHeader.visibility = android.view.View.GONE
        } else {
            binding.creditsFamilyHeader.text =
                context.getString(R.string.credits_spouse_header)
            bindPeople(context, binding.creditsFamilyContainer, content.family)
        }
        bindPeople(context, binding.creditsCreatorsContainer, content.creators)
        binding.creditsPrivacyLink.setOnClickListener {
            openPrivacyPolicy(context)
        }

        MaterialAlertDialogBuilder(context)
            .setView(binding.root)
            .setPositiveButton(R.string.credits_close, null)
            .show()
    }

    private fun openPrivacyPolicy(context: Context) {
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse(CreditsCatalog.PRIVACY_POLICY_URL)
        )
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    private fun bindPeople(
        context: Context,
        container: LinearLayout,
        people: List<CreditPerson>
    ) {
        val inflater = LayoutInflater.from(context)
        container.removeAllViews()
        for (person in people) {
            val item = ItemCreditPersonBinding.inflate(inflater, container, false)
            item.creditPersonName.text = person.name
            item.creditPersonRole.text = person.role
            val socialLabel = person.socialLabel
            item.creditPersonSocial.text = socialLabel.orEmpty()
            item.creditPersonSocial.visibility =
                if (socialLabel == null) android.view.View.GONE else android.view.View.VISIBLE
            container.addView(item.root)
        }
    }
}
