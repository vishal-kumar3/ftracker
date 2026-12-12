package com.ftracker.mobile.feature.notifications.presentation

import com.ftracker.mobile.core.ui.MoneyFormats
import androidx.annotation.StringRes
import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.ui.components.AmountModel
import com.ftracker.mobile.core.ui.components.AmountTone
import com.ftracker.mobile.core.ui.components.CategoryKeyModel
import com.ftracker.mobile.core.ui.components.CategoryKeyState
import com.ftracker.mobile.core.ui.components.TriageCardModel
import com.ftracker.mobile.core.ui.components.TriageKind
import com.ftracker.mobile.feature.budgets.domain.BudgetableCategories
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import java.text.NumberFormat

fun interface InboxText {
    fun get(@StringRes resId: Int, vararg args: Any): String
}

data class InboxProgress(val total: Int, val filed: Int)

object InboxUiModels {
    const val LOW_CONFIDENCE_THRESHOLD: Double = 0.70
    private val CARD_INSTRUMENT_TYPES: Set<String> = setOf("CREDIT_CARD", "DEBIT_CARD", "CARD")

    fun triage(item: TransactionInboxItem, timeLabel: String, text: InboxText): TriageCardModel {
        val digits: String = item.instrumentLastDigits
            ?.let { last: String -> text.get(R.string.accounts_digits_masked, last) }
            ?: text.get(R.string.accounts_digits_unknown)
        val digitsLabel: String = text.get(
            if (item.instrumentType in CARD_INSTRUMENT_TYPES) {
                R.string.inbox_card_number_label
            } else {
                R.string.inbox_account_digits_label
            },
            digits
        )
        val merchant: String? = item.merchantName?.takeIf { name: String -> name.isNotBlank() }
        val kind: TriageKind = when {
            item.isPossibleDuplicate -> TriageKind.DUPLICATE
            item.type == TransactionType.CREDIT -> TriageKind.CREDIT
            merchant == null -> TriageKind.UNKNOWN
            else -> TriageKind.DEFAULT
        }
        val tone: AmountTone = when (item.type) {
            TransactionType.CREDIT -> AmountTone.CREDIT
            TransactionType.TRANSFER -> AmountTone.NEUTRAL
            else -> AmountTone.DEBIT
        }
        val typeLabel: String = text.get(
            when (item.type) {
                TransactionType.CREDIT -> R.string.inbox_meta_money_in
                TransactionType.TRANSFER -> R.string.inbox_meta_transfer
                else -> R.string.inbox_meta_money_out
            }
        )
        val channel: String? = item.channel?.let { value: TransactionChannel -> channelLabelRes(value) }
            ?.let { resId: Int -> text.get(resId) }
        val confidence: String? = item.confidence
            ?.takeIf { value: Double -> value < LOW_CONFIDENCE_THRESHOLD }
            ?.let { value: Double ->
                text.get(R.string.inbox_confidence_format, NumberFormat.getPercentInstance().format(value))
            }
        val duplicateBody: String? = if (item.isPossibleDuplicate) {
            text.get(
                if (item.isDuplicateOfReviewed) {
                    R.string.notification_possible_duplicate_hint
                } else {
                    R.string.notification_possible_duplicate_pending_hint
                }
            )
        } else {
            null
        }
        val unknown: String = text.get(R.string.accounts_digits_unknown)
        val accountName: String? = item.accountDisplayName?.takeIf { name: String -> name.isNotBlank() }
        val accountLabel: String = if (accountName != null &&
            item.instrumentLastDigits != null &&
            accountName.endsWith(item.instrumentLastDigits)
        ) {
            accountName
        } else if (accountName != null) {
            text.get(R.string.inbox_triage_account, accountName, digitsLabel)
        } else {
            digitsLabel
        }
        return TriageCardModel(
            bankCode = item.sourceBankCode,
            accountLabel = accountLabel,
            timeLabel = timeLabel,
            amount = AmountModel(amountMinor = item.amountMinor ?: 0L, tone = tone, isSigned = true),
            merchant = merchant.orEmpty(),
            isMerchantUnknown = merchant == null,
            meta = listOfNotNull(typeLabel, channel, confidence).joinToString(" · "),
            kind = kind,
            duplicateBody = duplicateBody,
            duplicateSameAsLabel = duplicateSameAsLabel(item, text),
            creditPillText = if (kind == TriageKind.CREDIT) text.get(R.string.inbox_money_in_pill) else null,
            rawAlert = InboxRawAlert.body(item, unknown, text.get(R.string.notification_unparsed_detail)),
            alertSource = item.sourcePackage.ifBlank { null }
        )
    }

    /** "Same as Test Cafe · ₹145.00" naming the flagged twin, or null (default "Discard this one") when unknown. */
    fun duplicateSameAsLabel(item: TransactionInboxItem, text: InboxText): String? {
        if (!item.isPossibleDuplicate) {
            return null
        }
        val amount: String? = item.duplicateOfAmountMinor
            ?.let { minor: Long -> MoneyFormats.formatAbsolute(minor, item.currencyCode ?: "INR") }
        val parts: List<String> = listOfNotNull(item.duplicateOfMerchant?.takeIf { name -> name.isNotBlank() }, amount)
        return if (parts.isEmpty()) null else text.get(R.string.inbox_duplicate_same_as, parts.joinToString(" · "))
    }

    /**
     * Tray keys in order: the suggestion pinned to slot 1, then usage rank. Selecting never reorders. The Inbox
     * passes `slots = Int.MAX_VALUE` so every key is returned and [categoryPages] pages them; with a smaller
     * `slots`, a pick that is not visible (from the More sheet) takes the last slot.
     */
    fun categoryKeys(item: TransactionInboxItem, state: NotificationsUiState, slots: Int): List<CategoryKeyModel> {
        val chosenId: String? = item.transactionId
            ?.let { id: String -> state.pendingCategoryByTransactionId[id] }
            ?: item.categoryId
        val effectiveId: String? = state.categoryIdFor(item)
        val suggestedId: String? = state.suggestedCategoryIdFor(item)
        val eligible: List<LedgerCategory> = state.rankedCategories.filter { category: LedgerCategory ->
            BudgetableCategories.isBudgetable(category.id) || category.id == effectiveId || category.id == suggestedId
        }
        val pinned: List<LedgerCategory> = eligible.filter { category: LedgerCategory -> category.id == suggestedId }
        val ordered: List<LedgerCategory> = (pinned + (eligible - pinned.toSet())).take(slots.coerceAtLeast(0))
        val chosen: LedgerCategory? = eligible.firstOrNull { category: LedgerCategory -> category.id == chosenId }
        val visible: List<LedgerCategory> = if (chosen != null && ordered.isNotEmpty() && chosen !in ordered) {
            ordered.dropLast(1) + chosen
        } else {
            ordered
        }
        return visible.map { category: LedgerCategory ->
            CategoryKeyModel(
                categoryId = category.id,
                label = category.label,
                shortcut = null,
                state = when {
                    category.id == chosenId -> CategoryKeyState.SELECTED
                    chosenId == null && category.id == effectiveId -> CategoryKeyState.SUGGESTED
                    else -> CategoryKeyState.DEFAULT
                },
                emoji = category.emoji.takeUnless { category.isBuiltIn }
            )
        }
    }

    /**
     * Splits tray keys into pages of [pageSize]. Page 1 holds `pageSize - 1` keys plus More (`null`, always
     * last on page 1); the rest are chunked by [pageSize]. Zero keys still yield one page with only More.
     */
    fun categoryPages(keys: List<CategoryKeyModel>, pageSize: Int): List<List<CategoryKeyModel?>> {
        val size: Int = pageSize.coerceAtLeast(1)
        val first: List<CategoryKeyModel?> = keys.take(size - 1) + listOf<CategoryKeyModel?>(null)
        return listOf(first) + keys.drop(size - 1).chunked(size)
    }

    private fun channelLabelRes(channel: TransactionChannel): Int? {
        return when (channel) {
            TransactionChannel.UPI -> R.string.inbox_channel_upi
            TransactionChannel.IMPS -> R.string.inbox_channel_imps
            TransactionChannel.NEFT -> R.string.inbox_channel_neft
            TransactionChannel.RTGS -> R.string.inbox_channel_rtgs
            TransactionChannel.ATM -> R.string.inbox_channel_atm
            TransactionChannel.POS, TransactionChannel.CARD -> R.string.inbox_channel_card
            TransactionChannel.ONLINE -> R.string.inbox_channel_online
            TransactionChannel.WALLET, TransactionChannel.UNKNOWN -> null
        }
    }

    fun titleCase(raw: String): String =
        raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ") { word: String ->
            // Words that already carry an uppercase letter (iPhone, HDFC) are the user's casing; leave them.
            if (word.any { it.isUpperCase() }) word else word.replaceFirstChar { it.titlecase() }
        }

    // ponytail: ViewModel-held session. A finished batch starts over; undo still lowers filed.
    fun progress(previous: InboxProgress?, remaining: Int): InboxProgress {
        if (previous != null && previous.total > 0 && previous.filed >= previous.total && remaining > 0) {
            return InboxProgress(total = remaining, filed = 0)
        }
        val total: Int = maxOf(previous?.total ?: 0, remaining)
        return InboxProgress(total = total, filed = total - remaining)
    }
}
