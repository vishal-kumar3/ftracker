package com.ftracker.mobile.feature.notifications.presentation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.view.isVisible
import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.RegexTransactionParser
import com.ftracker.mobile.core.transactions.TeachSpan
import com.ftracker.mobile.core.transactions.TeachToken
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.transactions.UserTemplateMatcher
import com.ftracker.mobile.databinding.ItemInboxUnreadableBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.home.presentation.HomeMoney
import com.ftracker.mobile.feature.notifications.domain.InboxAlertWords
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.domain.UnmatchedTeachAlert
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

/** The card for a money alert the parser could not read: the user marks the amount and direction. */
class InboxUnreadableCard(
    private val binding: ItemInboxUnreadableBinding,
    private val onNotSpend: (String) -> Unit,
    private val onApprove: (String, List<TeachSpan>) -> Unit,
    private val onCopied: () -> Unit
) {
    private var alertId: String = ""
    private var message: String = ""
    private var tokens: List<TeachToken> = emptyList()
    private var amountIndex: Int? = null
    private var direction: TransactionType? = null

    init {
        binding.unreadableNotSpend.setOnClickListener { onNotSpend(alertId) }
        binding.unreadableApprove.setOnClickListener {
            val spans: List<TeachSpan>? = InboxAlertWords.teachSpans(tokens, amountIndex, direction)
            if (spans != null) {
                binding.unreadableApprove.isEnabled = false
                onApprove(alertId, spans)
            }
        }
        binding.unreadableCopy.setOnClickListener { button ->
            val clipboard = button.context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(null, message))
            onCopied()
        }
    }

    /** Stacks the two actions so neither label is squeezed at large text. */
    fun stackActions(): Unit {
        binding.unreadableActions.orientation = LinearLayout.VERTICAL
        for (index in 0 until binding.unreadableActions.childCount) {
            val button: View = binding.unreadableActions.getChildAt(index)
            val params = button.layoutParams as LinearLayout.LayoutParams
            params.width = ViewGroup.LayoutParams.MATCH_PARENT
            params.weight = 0f
            params.marginStart = 0
            button.layoutParams = params
        }
        val notSpend: View = binding.unreadableActions.getChildAt(0)
        binding.unreadableActions.removeView(notSpend)
        binding.unreadableActions.addView(notSpend)
        (notSpend.layoutParams as LinearLayout.LayoutParams).topMargin =
            notSpend.resources.getDimensionPixelSize(R.dimen.space_8)
    }

    /** [alert] is null when the message cannot be taught; only "Not a spend" is offered then. */
    fun bind(
        item: TransactionInboxItem,
        alert: UnmatchedTeachAlert?,
        account: AccountEntity?,
        dateLabel: String,
        positionLabel: String
    ): Unit {
        val context: Context = binding.root.context
        val next: String = alert?.normalizedText ?: listOf(item.title, item.text).joinToString("\n").trim()
        val source: String? = account?.displayName ?: item.sourceBankCode
        val bankCode: String? = item.sourceBankCode?.takeIf { value -> value.isNotBlank() }
        val showsBankMark: Boolean = account == null && bankCode != null
        binding.unreadableCardArt.isVisible = !showsBankMark
        binding.unreadableBankMark.isVisible = showsBankMark
        if (showsBankMark) {
            binding.unreadableBankMark.bind(bankCode)
        } else {
            binding.unreadableCardArt.setImageResource(
                inboxCardArt(account, item.sourceBankCode ?: item.sourcePackage)
            )
        }
        binding.unreadableSource.text = if (source == null) {
            context.getString(R.string.inbox_s8_unreadable_unknown_source, dateLabel)
        } else {
            context.getString(R.string.inbox_s8_unreadable_source, source, dateLabel)
        }
        binding.unreadablePosition.text = positionLabel
        if (item.alertId == alertId && next == message) {
            return
        }
        alertId = item.alertId
        message = next
        tokens = UserTemplateMatcher.tokenize(message)
        val isForeign: Boolean = RegexTransactionParser.hasOnlyForeignAmount(message)
        val isTeachable: Boolean = alert != null && !isForeign
        amountIndex = if (isTeachable) InboxAlertWords.guessAmountIndex(tokens) else null
        direction = InboxAlertWords.guessDirection(tokens)
        binding.root.scrollTo(0, 0)
        bindWords(isTeachable)
        bindDirection()
        renderChoices(isTeachable)
        if (isForeign) {
            binding.unreadableNote.isVisible = true
            binding.unreadableNote.setText(R.string.inbox_s8_teach_foreign)
        }
    }

    private fun bindWords(isTeachable: Boolean): Unit {
        binding.unreadableWords.removeAllViews()
        tokens.forEachIndexed { index, token ->
            val chip: Chip = newChip(binding.unreadableWords, token.text, R.layout.view_inbox_word_chip)
            chip.isCheckable = isTeachable
            chip.isChecked = index == amountIndex
            chip.setOnClickListener {
                if (isTeachable) {
                    amountIndex = index.takeIf { InboxAlertWords.amountMinor(token) != null }
                    renderChoices(true)
                }
            }
        }
    }

    private fun bindDirection(): Unit {
        binding.unreadableDirectionChoice.removeAllViews()
        listOf(
            TransactionType.DEBIT to R.string.inbox_s8_money_out,
            TransactionType.CREDIT to R.string.inbox_s8_money_in
        ).forEach { (type, label) ->
            val chip: Chip = newChip(binding.unreadableDirectionChoice, binding.root.context.getString(label))
            chip.id = View.generateViewId()
            chip.isChecked = type == direction
            chip.setOnClickListener {
                direction = type
                renderChoices(true)
            }
        }
    }

    private fun renderChoices(isTeachable: Boolean): Unit {
        val context: Context = binding.root.context
        val amount: Long? = amountIndex?.let { index -> InboxAlertWords.amountMinor(tokens[index]) }
        for (index in 0 until binding.unreadableWords.childCount) {
            (binding.unreadableWords.getChildAt(index) as Chip).isChecked = index == amountIndex
        }
        binding.unreadableQuestion.text = if (amount == null) {
            context.getString(R.string.inbox_s8_no_amount)
        } else {
            context.getString(R.string.inbox_s8_is_amount, HomeMoney.format(amount))
        }
        binding.unreadableQuestion.isVisible = isTeachable
        binding.unreadableHint.isVisible = isTeachable
        binding.unreadableHint.setText(R.string.inbox_s8_tap_word)
        binding.unreadableAmountChoice.isVisible = isTeachable
        binding.unreadableAmountChoice.removeAllViews()
        if (amount != null) {
            val yes: Chip = newChip(
                binding.unreadableAmountChoice,
                context.getString(R.string.inbox_s8_yes_amount, HomeMoney.format(amount))
            )
            yes.isChecked = true
        }
        val none: Chip = newChip(binding.unreadableAmountChoice, context.getString(R.string.inbox_s8_no_amount_here))
        none.isChecked = amount == null
        none.setOnClickListener {
            amountIndex = null
            renderChoices(true)
        }
        binding.unreadableDirectionLabel.isVisible = isTeachable
        binding.unreadableDirectionChoice.isVisible = isTeachable
        val canTeach: Boolean = InboxAlertWords.teachSpans(tokens, amountIndex, direction) != null
        binding.unreadableApprove.isVisible = isTeachable
        binding.unreadableApprove.isEnabled = canTeach
        binding.unreadableNote.isVisible = isTeachable
        binding.unreadableNote.setText(
            if (amount != null && !canTeach) {
                R.string.inbox_s8_teach_no_direction
            } else {
                R.string.inbox_s8_teach_local
            }
        )
    }

    /** Lets a failed or finished approve be retried. */
    fun refresh(): Unit {
        if (tokens.isNotEmpty()) {
            binding.unreadableApprove.isEnabled =
                InboxAlertWords.teachSpans(tokens, amountIndex, direction) != null
        }
    }

    private fun newChip(group: ChipGroup, label: String, layout: Int = R.layout.view_filter_chip): Chip {
        val chip: Chip = LayoutInflater.from(group.context).inflate(layout, group, false) as Chip
        chip.text = label
        group.addView(chip)
        return chip
    }
}
