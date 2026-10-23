package com.ftracker.mobile.feature.notifications.presentation

import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.ui.components.AmountTone
import com.ftracker.mobile.core.ui.components.CategoryKeyState
import com.ftracker.mobile.core.ui.components.TriageKind
import com.ftracker.mobile.feature.rules.domain.MerchantRuleRow
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InboxUiModelsTest {
    private val text: InboxText = InboxText { id, args -> "$id|" + args.joinToString("|") }

    @Test
    fun triage_cardInstrumentUsesCardLabel_elseAccount(): Unit {
        val card: TransactionInboxItem = item(instrumentType = "CREDIT_CARD")
        val model = InboxUiModels.triage(card, "time", text)
        assertTrue(model.accountLabel.contains(R.string.inbox_card_number_label.toString()))
        val account: TransactionInboxItem = item(instrumentType = "BANK")
        val accountModel = InboxUiModels.triage(account, "time", text)
        assertTrue(accountModel.accountLabel.contains(R.string.inbox_account_digits_label.toString()))
    }

    @Test
    fun triage_duplicateUsesReviewedOrPendingHint(): Unit {
        val reviewed = InboxUiModels.triage(item(isDuplicate = true, isReviewedDuplicate = true), "time", text)
        assertEquals(TriageKind.DUPLICATE, reviewed.kind)
        assertTrue(reviewed.duplicateBody!!.contains(R.string.notification_possible_duplicate_hint.toString()))
        val pending = InboxUiModels.triage(item(isDuplicate = true), "time", text)
        assertTrue(pending.duplicateBody!!.contains(R.string.notification_possible_duplicate_pending_hint.toString()))
    }

    @Test
    fun triage_creditPillAndTransferNeutralTone(): Unit {
        val credit = InboxUiModels.triage(item(type = TransactionType.CREDIT), "time", text)
        assertEquals(TriageKind.CREDIT, credit.kind)
        assertEquals(AmountTone.CREDIT, credit.amount.tone)
        assertEquals(text.get(R.string.inbox_money_in_pill), credit.creditPillText)
        val transfer = InboxUiModels.triage(item(type = TransactionType.TRANSFER), "time", text)
        assertEquals(AmountTone.NEUTRAL, transfer.amount.tone)
    }

    @Test
    fun triage_unknownMerchantFlagsUnknown(): Unit {
        val model = InboxUiModels.triage(item(merchant = null), "time", text)
        assertEquals(TriageKind.UNKNOWN, model.kind)
        assertTrue(model.isMerchantUnknown)
    }

    @Test
    fun triage_confidenceOnlyBelow70Percent(): Unit {
        val low = InboxUiModels.triage(item(confidence = 0.5), "time", text)
        assertTrue(low.meta.contains(R.string.inbox_confidence_format.toString()))
        val high = InboxUiModels.triage(item(confidence = 0.9), "time", text)
        assertTrue(!high.meta.contains(R.string.inbox_confidence_format.toString()))
    }

    @Test
    fun categoryKeys_pendingSelected_ruleSuggested_moneyInOnlyWhenEffective(): Unit {
        val categories: List<LedgerCategory> = listOf(
            category("dining", "Dining"),
            category("groceries", "Groceries"),
            category("refund", "Refund")
        )
        val pending: NotificationsUiState = state(categories).copy(
            pendingCategoryByTransactionId = mapOf("t" to "dining")
        )
        val pendingKeys = InboxUiModels.categoryKeys(item(), pending)
        assertEquals(CategoryKeyState.SELECTED, pendingKeys.first { key -> key.categoryId == "dining" }.state)
        assertNull(pendingKeys.firstOrNull { key -> key.categoryId == "refund" })
        val ruled: NotificationsUiState = state(categories).copy(
            merchantRules = listOf(MerchantRuleRow("r", "cafe", "groceries", 0L))
        )
        val suggested = InboxUiModels.categoryKeys(item(merchant = "Sample Cafe"), ruled)
        assertEquals(CategoryKeyState.SUGGESTED, suggested.first { key -> key.categoryId == "groceries" }.state)
        val refunded: NotificationsUiState = state(categories).copy(
            pendingCategoryByTransactionId = mapOf("t" to "refund")
        )
        val withRefund = InboxUiModels.categoryKeys(item(), refunded)
        assertEquals(CategoryKeyState.SELECTED, withRefund.first { key -> key.categoryId == "refund" }.state)
    }

    @Test
    fun triage_channelLabelAndAccountDigitsAreNotRepeated(): Unit {
        val labels: Map<Int, String> = mapOf(
            R.string.inbox_meta_money_out to "Money out",
            R.string.inbox_channel_card to "Card",
            R.string.inbox_channel_upi to "UPI"
        )
        val labeled: InboxText = InboxText { id, _ -> labels[id] ?: "$id" }
        val card = InboxUiModels.triage(
            item(channel = TransactionChannel.CARD, accountName = "SBI Card 6402", digits = "6402"),
            "time",
            labeled
        )
        assertEquals("SBI Card 6402", card.accountLabel)
        assertTrue(card.meta.contains("Card"))
        val upi = InboxUiModels.triage(item(channel = TransactionChannel.UPI), "time", labeled)
        assertTrue(upi.meta.contains("UPI"))
    }

    @Test
    fun progress_countsFiledAndUndoLowersFiled(): Unit {
        val start: InboxProgress = InboxUiModels.progress(null, 3)
        assertEquals(InboxProgress(3, 0), start)
        val filed: InboxProgress = InboxUiModels.progress(start, 2)
        assertEquals(InboxProgress(3, 1), filed)
        assertEquals(InboxProgress(3, 0), InboxUiModels.progress(filed, 3))
        val cleared: InboxProgress = InboxUiModels.progress(start, 0)
        assertEquals(InboxProgress(3, 3), cleared)
        assertEquals(InboxProgress(1, 0), InboxUiModels.progress(cleared, 1))
    }

    private fun state(categories: List<LedgerCategory>): NotificationsUiState {
        return NotificationsUiState(categories = categories)
    }

    private fun category(id: String, label: String): LedgerCategory {
        return LedgerCategory(id = id, label = label, position = 0, isBuiltIn = true, updatedAtEpochMs = 0L)
    }

    private fun item(
        type: TransactionType = TransactionType.DEBIT,
        merchant: String? = "Sample Cafe",
        instrumentType: String? = "BANK",
        isDuplicate: Boolean = false,
        isReviewedDuplicate: Boolean = false,
        confidence: Double? = 1.0,
        channel: TransactionChannel? = null,
        accountName: String? = null,
        digits: String? = "1234"
    ): TransactionInboxItem {
        return TransactionInboxItem(
            alertId = "a",
            transactionId = "t",
            sourcePackage = "bank.app",
            title = "Sample",
            text = "body",
            postedAtEpochMs = 0L,
            sourceBankCode = "AXIS",
            type = type,
            amountMinor = 34900L,
            currencyCode = "INR",
            channel = channel,
            instrumentType = instrumentType,
            instrumentLastDigits = digits,
            accountDisplayName = accountName,
            merchantName = merchant,
            reference = "REF",
            confidence = confidence,
            isReviewed = false,
            isPossibleDuplicate = isDuplicate,
            hasParsedTransaction = true,
            isDuplicateOfReviewed = isReviewedDuplicate
        )
    }

    @Test
    fun titleCase_capitalizesEachWordAndTrims(): Unit {
        org.junit.Assert.assertEquals("Gym Membership", InboxUiModels.titleCase("  gym   MEMBERSHIP "))
    }
}
