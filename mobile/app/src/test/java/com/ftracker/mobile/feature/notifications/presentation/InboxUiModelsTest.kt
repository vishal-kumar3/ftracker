package com.ftracker.mobile.feature.notifications.presentation

import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.ui.components.AmountTone
import com.ftracker.mobile.core.ui.components.CategoryKeyModel
import com.ftracker.mobile.core.ui.components.CategoryKeyState
import com.ftracker.mobile.core.ui.components.TriageKind
import com.ftracker.mobile.feature.rules.domain.MerchantRuleRow
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.ApprovalPreview
import com.ftracker.mobile.feature.transactions.domain.CategoryUsage
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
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
    fun triage_flaggedRowIsDuplicateKind(): Unit {
        assertEquals(TriageKind.DUPLICATE, InboxUiModels.triage(item(isDuplicate = true), "time", text).kind)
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
    fun nameConfirmation_isRequiredForUnclearMerchantUntilConfirmed(): Unit {
        val uncertain = item(confidence = 0.60)
        assertTrue(InboxUiModels.needsNameConfirmation(uncertain, state(emptyList())))
        assertFalse(
            InboxUiModels.needsNameConfirmation(
                item(confidence = 0.95),
                state(emptyList())
            )
        )
        assertFalse(
            InboxUiModels.needsNameConfirmation(
                uncertain,
                state(emptyList()).copy(confirmedMerchantTransactionIds = setOf("t"))
            )
        )
        assertTrue(InboxUiModels.needsNameConfirmation(item(merchant = null), state(emptyList())))
    }

    @Test
    fun approveButtonNamesCategoryOrRequestsOne(): Unit {
        assertEquals(
            text.get(R.string.inbox_s8_approve_as, "Dining"),
            InboxUiModels.approveButtonText("Dining", needsCategory = false, text)
        )
        assertEquals(
            text.get(R.string.inbox_s8_pick_category),
            InboxUiModels.approveButtonText(null, needsCategory = true, text)
        )
        assertEquals(
            text.get(R.string.action_approve),
            InboxUiModels.approveButtonText(null, needsCategory = false, text)
        )
    }

    @Test
    fun triage_highConfidenceHidesChipAndWhy(): Unit {
        val highNinety: TransactionInboxItem = item(
            confidence = 0.90,
            parseReasons = "TRUSTED_SENDER,GENERIC_PATTERN"
        )
        val actualNinety = InboxUiModels.triage(highNinety, "time", text)
        assertNull(actualNinety.confidenceChip)
        assertNull(actualNinety.whyLine)
        val highEightyFive: TransactionInboxItem = item(
            confidence = 0.85,
            parseReasons = "TRUSTED_SENDER,GENERIC_PATTERN"
        )
        val actualEightyFive = InboxUiModels.triage(highEightyFive, "time", text)
        assertNull(actualEightyFive.confidenceChip)
        assertNull(actualEightyFive.whyLine)
    }

    @Test
    fun triage_mediumAndLowConfidenceShowChip(): Unit {
        val mediumEighty = InboxUiModels.triage(item(confidence = 0.80), "time", text)
        val mediumSixtyFive = InboxUiModels.triage(item(confidence = 0.65), "time", text)
        val lowFifty = InboxUiModels.triage(item(confidence = 0.50), "time", text)
        assertEquals(text.get(R.string.inbox_confidence_medium), mediumEighty.confidenceChip)
        assertEquals(text.get(R.string.inbox_confidence_medium), mediumSixtyFive.confidenceChip)
        assertEquals(text.get(R.string.inbox_confidence_low), lowFifty.confidenceChip)
        assertNotEquals(mediumEighty.confidenceChip, lowFifty.confidenceChip)
    }

    @Test
    fun triage_metaOmitsConfidencePercent(): Unit {
        val low = InboxUiModels.triage(item(confidence = 0.50), "time", text)
        assertFalse(low.meta.contains(R.string.inbox_confidence_format.toString()))
        val medium = InboxUiModels.triage(item(confidence = 0.80), "time", text)
        assertFalse(medium.meta.contains(R.string.inbox_confidence_format.toString()))
        val high = InboxUiModels.triage(item(confidence = 0.90), "time", text)
        assertFalse(high.meta.contains(R.string.inbox_confidence_format.toString()))
    }

    @Test
    fun triage_identifierPrefersVpaThenUtrThenMask(): Unit {
        val vpaItem: TransactionInboxItem = item(
            payeeVpa = "asha.test@okaxis",
            reference = "600000001357",
            digits = "1357",
            sourceBankCode = "HDFC"
        )
        val actualVpa = InboxUiModels.triage(vpaItem, "time", text)
        val vpaIdentifier: String = actualVpa.identifier ?: error("missing VPA identifier")
        assertTrue(vpaIdentifier.contains(R.string.inbox_identifier_payee.toString()))
        assertTrue(vpaIdentifier.contains("asha.test@okaxis"))
        assertFalse(vpaIdentifier.contains("***"))
        assertTrue(vpaIdentifier.contains(R.string.inbox_identifier_utr.toString()))
        assertTrue(vpaIdentifier.contains("600000001357"))
        val payerItem: TransactionInboxItem = item(
            payeeVpa = null,
            payerVpa = "payer.test@okhdfc",
            reference = null,
            digits = "1357"
        )
        val actualPayer = InboxUiModels.triage(payerItem, "time", text)
        val payerIdentifier: String = actualPayer.identifier ?: error("missing payer identifier")
        assertTrue(payerIdentifier.contains(R.string.inbox_identifier_payer.toString()))
        assertTrue(payerIdentifier.contains("payer.test@okhdfc"))
        val utrItem: TransactionInboxItem = item(
            payeeVpa = null,
            reference = "600000001357",
            digits = "1357",
            sourceBankCode = "HDFC"
        )
        val actualUtr = InboxUiModels.triage(utrItem, "time", text)
        val utrIdentifier: String = actualUtr.identifier ?: error("missing UTR identifier")
        assertTrue(utrIdentifier.contains(R.string.inbox_identifier_utr.toString()))
        assertTrue(utrIdentifier.contains("600000001357"))
        val shortRefItem: TransactionInboxItem = item(
            payeeVpa = null,
            reference = "412842",
            utr = "412842",
            referenceKind = "REFERENCE",
            digits = "1357"
        )
        val actualShortRef = InboxUiModels.triage(shortRefItem, "time", text)
        val shortRefIdentifier: String = actualShortRef.identifier ?: error("missing ref identifier")
        assertTrue(shortRefIdentifier.contains(R.string.inbox_identifier_ref.toString()))
        assertFalse(shortRefIdentifier.contains(R.string.inbox_identifier_utr.toString()))
        assertTrue(shortRefIdentifier.contains("412842"))
        val labeledUtrItem: TransactionInboxItem = item(
            payeeVpa = null,
            reference = "ABCDH0001357",
            utr = "ABCDH0001357",
            referenceKind = "UTR",
            digits = "1357"
        )
        val actualLabeledUtr = InboxUiModels.triage(labeledUtrItem, "time", text)
        val labeledUtrIdentifier: String = actualLabeledUtr.identifier ?: error("missing labeled UTR")
        assertTrue(labeledUtrIdentifier.contains(R.string.inbox_identifier_utr.toString()))
        val maskItem: TransactionInboxItem = item(
            payeeVpa = null,
            reference = null,
            payeeAccountMask = "XX2468",
            digits = "1357",
            sourceBankCode = "HDFC"
        )
        val actualMask = InboxUiModels.triage(maskItem, "time", text)
        val maskIdentifier: String = actualMask.identifier ?: error("missing mask identifier")
        assertTrue(maskIdentifier.contains(R.string.inbox_identifier_mask.toString()))
        assertTrue(maskIdentifier.contains("XX2468"))
        assertFalse(maskIdentifier.contains("asha.test@okaxis"))
        val digitsOnly: TransactionInboxItem = item(
            payeeVpa = null,
            reference = null,
            digits = "1357",
            sourceBankCode = "HDFC"
        )
        assertNull(InboxUiModels.triage(digitsOnly, "time", text).identifier)
    }

    @Test
    fun triage_whyLineUsesStoredReasonsProblemFirst(): Unit {
        val medium: TransactionInboxItem = item(
            confidence = 0.80,
            parseReasons = "TRUSTED_SENDER,GENERIC_PATTERN,PAYEE_CLEANED"
        )
        val actualMedium = InboxUiModels.triage(medium, "time", text)
        val whyLine: String = actualMedium.whyLine ?: error("missing why line")
        assertTrue(whyLine.contains(R.string.inbox_why_medium.toString()))
        assertTrue(whyLine.contains(R.string.inbox_reason_generic_pattern.toString()))
        assertTrue(whyLine.contains(R.string.inbox_reason_payee_cleaned.toString()))
        assertTrue(whyLine.contains(R.string.inbox_reason_trusted_sender.toString()))
        assertFalse(whyLine.contains("GENERIC_PATTERN"))
        assertFalse(whyLine.contains("PAYEE_CLEANED"))
        assertFalse(whyLine.contains("TRUSTED_SENDER"))
        val problemAt: Int = whyLine.indexOf(R.string.inbox_reason_generic_pattern.toString())
        val trustedAt: Int = whyLine.indexOf(R.string.inbox_reason_trusted_sender.toString())
        val cleanedAt: Int = whyLine.indexOf(R.string.inbox_reason_payee_cleaned.toString())
        assertTrue(problemAt >= 0)
        assertTrue(trustedAt >= 0)
        assertTrue(cleanedAt >= 0)
        assertTrue(problemAt < trustedAt)
        assertTrue(problemAt < cleanedAt)
        val low: TransactionInboxItem = item(
            confidence = 0.50,
            parseReasons = "GENERIC_PATTERN"
        )
        val actualLow = InboxUiModels.triage(low, "time", text)
        val lowWhy: String = actualLow.whyLine ?: error("missing low why line")
        assertTrue(lowWhy.contains(R.string.inbox_why_low.toString()))
        val high: TransactionInboxItem = item(
            confidence = 0.90,
            parseReasons = "TRUSTED_SENDER,GENERIC_PATTERN"
        )
        assertNull(InboxUiModels.triage(high, "time", text).whyLine)
        val emptyReasons: TransactionInboxItem = item(confidence = 0.50, parseReasons = null)
        assertNull(InboxUiModels.triage(emptyReasons, "time", text).whyLine)
        val blankReasons: TransactionInboxItem = item(confidence = 0.50, parseReasons = "")
        assertNull(InboxUiModels.triage(blankReasons, "time", text).whyLine)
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
            R.string.inbox_s8_meta_out to "Money out",
            R.string.inbox_channel_card to "Card",
            R.string.inbox_channel_upi to "UPI"
        )
        val labeled: InboxText = InboxText { id, args -> (listOf(labels[id] ?: "$id") + args).joinToString(" ") }
        val card = InboxUiModels.triage(
            item(channel = TransactionChannel.CARD, accountName = "SBI Card 6402", digits = "6402"),
            "time",
            labeled
        )
        assertEquals("SBI Card 6402", card.accountLabel)
        assertTrue(card.meta.contains("card"))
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
    fun categoryKeys_unboundedSlotsReturnsEveryEligibleKey(): Unit {
        val categories: List<LedgerCategory> = (0 until 20).map { index: Int -> category("custom_$index", "C$index") }
        val keys: List<CategoryKeyModel> = InboxUiModels.categoryKeys(item(), state(categories), slots = Int.MAX_VALUE)
        assertEquals(20, keys.size)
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
        digits: String? = "1234",
        sourceBankCode: String? = "AXIS",
        reference: String? = "REF",
        payeeVpa: String? = null,
        payerVpa: String? = null,
        parseReasons: String? = null,
        utr: String? = null,
        referenceKind: String? = null,
        payeeAccountMask: String? = null
    ): TransactionInboxItem {
        return TransactionInboxItem(
            alertId = "a",
            transactionId = "t",
            sourcePackage = "bank.app",
            title = "Sample",
            text = "body",
            postedAtEpochMs = 0L,
            sourceBankCode = sourceBankCode,
            type = type,
            amountMinor = 34900L,
            currencyCode = "INR",
            channel = channel,
            instrumentType = instrumentType,
            instrumentLastDigits = digits,
            accountDisplayName = accountName,
            merchantName = merchant,
            reference = reference,
            confidence = confidence,
            isReviewed = false,
            isPossibleDuplicate = isDuplicate,
            hasParsedTransaction = true,
            isDuplicateOfReviewed = isReviewedDuplicate,
            payeeVpa = payeeVpa,
            payerVpa = payerVpa,
            parseReasons = parseReasons,
            utr = utr,
            referenceKind = referenceKind,
            payeeAccountMask = payeeAccountMask
        )
    }

    @Test
    fun timeLabel_namesTodayAndYesterdayInIst(): Unit {
        val now: Long = Instant.parse("2026-12-27T06:00:00Z").toEpochMilli()
        val today = InboxUiModels.timeLabel(Instant.parse("2026-12-26T18:31:00Z").toEpochMilli(), now, text)
        val yesterday = InboxUiModels.timeLabel(Instant.parse("2026-12-26T18:29:00Z").toEpochMilli(), now, text)
        val older = InboxUiModels.timeLabel(Instant.parse("2026-12-20T06:00:00Z").toEpochMilli(), now, text)
        assertTrue(today.startsWith("${R.string.inbox_s8_today}|"))
        assertTrue(yesterday.startsWith("${R.string.inbox_s8_yesterday}|"))
        assertTrue(older.startsWith("20 "))
    }

    @Test
    fun uncountedMinor_countsOnlyUnreviewedParsedDebits(): Unit {
        val items: List<TransactionInboxItem> = listOf(
            item(),
            item(type = TransactionType.CREDIT),
            item().copy(isReviewed = true),
            item().copy(hasParsedTransaction = false)
        )
        assertEquals(34900L, InboxUiModels.uncountedMinor(items))
    }

    @Test
    fun minutesFromTwin_needsBothTimes(): Unit {
        val flagged: TransactionInboxItem = item(isDuplicate = true)
            .copy(occurredAtEpochMs = 0L, duplicateOfOccurredAtEpochMs = 180_000L)
        assertEquals(3L, InboxUiModels.minutesFromTwin(flagged))
        assertNull(InboxUiModels.minutesFromTwin(flagged.copy(isTimeUnknown = true)))
        assertNull(InboxUiModels.minutesFromTwin(item(isDuplicate = true)))
    }

    @Test
    fun monthSpendDelta_isWhatApprovingAdds(): Unit {
        val now: Long = Instant.parse("2026-12-27T06:00:00Z").toEpochMilli()
        val candidate = TransactionEntity(
            id = "t",
            sourceAlertId = "a",
            sourceBankCode = null,
            type = TransactionType.DEBIT.name,
            amountMinor = 34900L,
            currencyCode = "INR",
            channel = "UPI",
            instrumentType = "UNKNOWN",
            instrumentLastDigits = null,
            merchantName = "Sample Cafe",
            reference = null,
            availableBalanceMinor = null,
            confidence = 1.0,
            occurredAtEpochMs = now,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
            deletedAtEpochMs = null,
            isReviewed = false,
            possibleDuplicateOfId = null,
            categoryId = null,
            accountId = null,
            transferCounterpartyAccountId = null
        )
        val inputState: NotificationsUiState = NotificationsUiState(transactions = listOf(candidate))
        val preview: ApprovalPreview = ApprovalPreview.calculate(
            transactions = inputState.transactions,
            candidate = candidate,
            categoryId = null,
            categoryBudgets = emptyList(),
            nowEpochMs = now
        )
        assertEquals(34900L, InboxUiModels.monthSpendDeltaMinor(item(), preview, inputState, now))
    }

    @Test
    fun titleCase_capitalizesEachWordAndTrims(): Unit {
        org.junit.Assert.assertEquals("Gym MEMBERSHIP", InboxUiModels.titleCase("  gym   MEMBERSHIP "))
        org.junit.Assert.assertEquals("iPhone", InboxUiModels.titleCase("iPhone"))
        org.junit.Assert.assertEquals("HDFC", InboxUiModels.titleCase("HDFC"))
        org.junit.Assert.assertEquals("Swiggy", InboxUiModels.titleCase("swiggy"))
    }
}
