package com.ftracker.mobile.feature.notifications.presentation

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.LayoutInflater
import androidx.core.view.isVisible
import com.ftracker.mobile.R
import com.ftracker.mobile.databinding.DialogInboxBankMessageBinding
import com.ftracker.mobile.feature.notifications.domain.HighlightKind
import com.ftracker.mobile.feature.notifications.domain.InboxAlertWords
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.google.android.material.bottomsheet.BottomSheetDialog

/** "What the bank sent": the message with the words the parser used marked. */
object InboxBankMessageSheet {
    fun show(context: Context, item: TransactionInboxItem, timeLabel: String, onWrong: () -> Unit): Unit {
        val sheet: BottomSheetDialog = BottomSheetDialog(context, R.style.ThemeOverlay_Ftracker_BottomSheetDialog)
        val binding: DialogInboxBankMessageBinding =
            DialogInboxBankMessageBinding.inflate(LayoutInflater.from(sheet.context))
        val unknown: String = context.getString(R.string.accounts_digits_unknown)
        val body: String = InboxRawAlert.body(item, unknown, context.getString(R.string.notification_unparsed_detail))
        val highlights = if (item.hasParsedTransaction) {
            InboxAlertWords.highlights(body, item.amountMinor, item.instrumentLastDigits, item.merchantName)
        } else {
            emptyList()
        }
        val marked: SpannableString = SpannableString(body)
        for (highlight in highlights) {
            val start: Int = highlight.range.first
            val end: Int = highlight.range.last + 1
            listOf(
                BackgroundColorSpan(context.getColor(R.color.inbox_paper_highlight)),
                ForegroundColorSpan(context.getColor(R.color.card_on_ink)),
                StyleSpan(Typeface.BOLD)
            ).forEach { span -> marked.setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        }
        binding.messageBody.text = marked
        binding.messageSubtitle.text = context.getString(R.string.inbox_s8_message_subtitle, timeLabel)
        binding.messageSource.isVisible = item.sourcePackage.isNotBlank()
        binding.messageSource.text = item.sourcePackage
        val words: List<String> = highlights.map { highlight ->
            context.getString(
                when (highlight.kind) {
                    HighlightKind.AMOUNT -> R.string.inbox_s8_message_word_amount
                    HighlightKind.CARD -> R.string.inbox_s8_message_word_digits
                    HighlightKind.NAME -> R.string.inbox_s8_message_word_name
                }
            )
        }
        binding.messageMarkedNote.isVisible = words.isNotEmpty()
        binding.messageMarkedNote.text = context.getString(
            R.string.inbox_s8_message_marked,
            words.joinToString(", ")
        )
        binding.messageClose.setOnClickListener { sheet.dismiss() }
        binding.messageWrong.setOnClickListener {
            sheet.dismiss()
            onWrong()
        }
        sheet.setContentView(binding.root)
        sheet.show()
    }
}
