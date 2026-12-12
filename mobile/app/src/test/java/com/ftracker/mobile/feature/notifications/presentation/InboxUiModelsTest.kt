package com.ftracker.mobile.feature.notifications.presentation

import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.ui.components.AmountTone
import com.ftracker.mobile.core.ui.components.CategoryKeyModel
import com.ftracker.mobile.core.ui.components.CategoryKeyState
import com.ftracker.mobile.core.ui.components.TriageKind
import com.ftracker.mobile.feature.rules.domain.MerchantRuleRow
import com.ftracker.mobile.feature.transactions.domain.CategoryUsage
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
        val pendingKeys = InboxUiModels.categoryKeys(item(), pending, slots = 7)
        assertEquals(CategoryKeyState.SELECTED, pendingKeys.first { key -> key.categoryId == "dining" }.state)
        assertNull(pendingKeys.firstOrNull { key -> key.categoryId == "refund" })
        val ruled: NotificationsUiState = state(categories).copy(
            merchantRules = listOf(MerchantRuleRow("r", "cafe", "groceries", 0L))
        )
        val suggested = InboxUiModels.categoryKeys(item(merchant = "Sample Cafe"), ruled, slots = 7)
        assertEquals(CategoryKeyState.SUGGESTED, suggested.first { key -> key.categoryId == "groceries" }.state)
        val refunded: NotificationsUiState = state(categories).copy(
            pendingCategoryByTransactionId = mapOf("t" to "refund")
        )
        val withRefund = InboxUiModels.categoryKeys(item(), refunded, slots = 7)
        assertEquals(CategoryKeyState.SELECTED, withRefund.first { key -> key.categoryId == "refund" }.state)
    }

    @Test
    fun categoryKeys_suggestedPinned_thenUsageRank_cappedToSlots(): Unit {
        val inputState: NotificationsUiState = rankedState()
        val actualShort = InboxUiModels.categoryKeys(item(merchant = "Metro Ride"), inputState, slots = 3)
        assertEquals(listOf("transport", "bills", "gym"), actualShort.map { key -> key.categoryId })
        assertEquals(CategoryKeyState.SUGGESTED, actualShort.first().state)
        assertEquals("🏋️", actualShort.last().emoji)
        assertNull(actualShort[1].emoji)
        val actualTall = InboxUiModels.categoryKeys(item(merchant = "Metro Ride"), inputState, slots = 7)
        assertEquals(
            listOf("transport", "bills", "gym", "dining", "groceries", "shopping"),
            actualTall.map { key -> key.categoryId }
        )
    }

    @Test
    fun categoryKeys_noUsage_keepsCatalogOrder(): Unit {
        val inputState: NotificationsUiState = rankedState().copy(categoryUsage = emptyList())
        val actual = InboxUiModels.categoryKeys(item(merchant = null), inputState, slots = 3)
        assertEquals(listOf("dining", "groceries", "transport"), actual.map { key -> key.categoryId })
    }

    @Test
    fun categoryKeys_selectNeverReorders_offGridPickTakesLastSlot(): Unit {
        val inputState: NotificationsUiState = rankedState()
        val expectedIds: List<String?> = listOf("transport", "bills", "gym")
        val tapped: NotificationsUiState = inputState.copy(pendingCategoryByTransactionId = mapOf("t" to "bills"))
        val actualTapped = InboxUiModels.categoryKeys(item(merchant = "Metro Ride"), tapped, slots = 3)
        assertEquals(expectedIds, actualTapped.map { key -> key.categoryId })
        assertEquals(CategoryKeyState.SELECTED, actualTapped[1].state)
        val picked: NotificationsUiState = inputState.copy(pendingCategoryByTransactionId = mapOf("t" to "shopping"))
        val actualPicked = InboxUiModels.categoryKeys(item(merchant = "Metro Ride"), picked, slots = 3)
        assertEquals(listOf("transport", "bills", "shopping"), actualPicked.map { key -> key.categoryId })
        assertEquals(CategoryKeyState.SELECTED, actualPicked.last().state)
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
    fun cardsAfterCurrentCount_excludesCardOnScreen(): Unit {
        assertEquals(0, NotificationsUiState(reviewQueue = emptyList()).cardsAfterCurrentCount)
        val one: List<TransactionInboxItem> = List(1) { item() }
        val lastCard: NotificationsUiState = NotificationsUiState(reviewQueue = one)
        assertEquals(0, lastCard.cardsAfterCurrentCount)
        assertEquals(1, lastCard.remainingCount)
        val six: NotificationsUiState = NotificationsUiState(reviewQueue = List(6) { item() })
        assertEquals(5, six.cardsAfterCurrentCount)
        assertEquals(6, six.remainingCount)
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

    private fun rankedState(): NotificationsUiState {
        val categories: List<LedgerCategory> = listOf(
            category("dining", "Dining"),
            category("groceries", "Groceries"),
            category("transport", "Transport"),
            category("shopping", "Shopping"),
            category("bills", "Bills"),
            category("income", "Income"),
            LedgerCategory("gym", "Gym", position = 6, isBuiltIn = false, updatedAtEpochMs = 0L, emoji = "🏋️")
        )
        return NotificationsUiState(
            categories = categories,
            merchantRules = listOf(MerchantRuleRow("r", "metro", "transport", 0L)),
            categoryUsage = listOf(
                CategoryUsage("bills", uses = 5, lastUsedAtEpochMs = 10L),
                CategoryUsage("gym", uses = 3, lastUsedAtEpochMs = 20L),
                CategoryUsage("income", uses = 9, lastUsedAtEpochMs = 30L)
            )
        )
    }

    @Test
    fun categoryPages_moreOnlyEndsPageOne_restChunkedByPageSize(): Unit {
        val keys: List<CategoryKeyModel> = keys(26)
        val pages: List<List<CategoryKeyModel?>> = InboxUiModels.categoryPages(keys, pageSize = 8)
        assertEquals(listOf(8, 8, 8, 3), pages.map { page: List<CategoryKeyModel?> -> page.size })
        assertNull(pages.first().last())
        assertEquals(1, pages.flatten().count { key: CategoryKeyModel? -> key == null })
        assertEquals(keys, pages.flatten().filterNotNull())
    }

    @Test
    fun categoryPages_noKeys_isOnePageWithOnlyMore(): Unit {
        val pages: List<List<CategoryKeyModel?>> = InboxUiModels.categoryPages(emptyList(), pageSize = 8)
        assertEquals(listOf(listOf<CategoryKeyModel?>(null)), pages)
    }

    @Test
    fun categoryPages_shortScreenPagesOfFour(): Unit {
        val pages: List<List<CategoryKeyModel?>> = InboxUiModels.categoryPages(keys(7), pageSize = 4)
        assertEquals(listOf(4, 4), pages.map { page: List<CategoryKeyModel?> -> page.size })
        assertEquals(listOf("c0", "c1", "c2", null), pages.first().map { key: CategoryKeyModel? -> key?.categoryId })
        val exact: List<List<CategoryKeyModel?>> = InboxUiModels.categoryPages(keys(3), pageSize = 4)
        assertEquals(1, exact.size)
    }

    @Test
    fun categoryKeys_unboundedSlotsReturnsEveryEligibleKey(): Unit {
        val categories: List<LedgerCategory> = (0 until 20).map { index: Int -> category("custom_$index", "C$index") }
        val keys: List<CategoryKeyModel> = InboxUiModels.categoryKeys(item(), state(categories), slots = Int.MAX_VALUE)
        assertEquals(20, keys.size)
    }

    private fun keys(count: Int): List<CategoryKeyModel> {
        return (0 until count).map { index: Int ->
            CategoryKeyModel("c$index", "C$index", null, CategoryKeyState.DEFAULT)
        }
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
    fun duplicateSameAsLabel_namesTheTwinOrFallsBack(): Unit {
        val text = InboxText { resId: Int, args: Array<out Any> ->
            if (resId == com.ftracker.mobile.R.string.inbox_duplicate_same_as) "Same as ${args[0]}" else "x"
        }
        val flagged = item(isDuplicate = true).copy(duplicateOfMerchant = "Test Cafe", duplicateOfAmountMinor = 14500L)
        val label: String? = InboxUiModels.duplicateSameAsLabel(flagged, text)
        org.junit.Assert.assertTrue(label!!.startsWith("Same as Test Cafe · "))
        org.junit.Assert.assertTrue(label.contains("145"))
        org.junit.Assert.assertNull(InboxUiModels.duplicateSameAsLabel(item(isDuplicate = true), text))
        org.junit.Assert.assertNull(
            InboxUiModels.duplicateSameAsLabel(item().copy(duplicateOfMerchant = "Test Cafe"), text)
        )
    }

    @Test
    fun titleCase_capitalizesEachWordAndTrims(): Unit {
        org.junit.Assert.assertEquals("Gym MEMBERSHIP", InboxUiModels.titleCase("  gym   MEMBERSHIP "))
        org.junit.Assert.assertEquals("iPhone", InboxUiModels.titleCase("iPhone"))
        org.junit.Assert.assertEquals("HDFC", InboxUiModels.titleCase("HDFC"))
        org.junit.Assert.assertEquals("Swiggy", InboxUiModels.titleCase("swiggy"))
    }
}
