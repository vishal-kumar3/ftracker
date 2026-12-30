package com.ftracker.mobile.feature.rules.presentation

import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.rules.domain.MerchantRuleRow
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import kotlin.test.Test
import kotlin.test.assertEquals

class RuleMatchCountsTest {
    @Test
    fun waitingInbox_countsOnlyUnreviewedItemsMatchedByThisFirstMatchRule(): Unit {
        val inputRule: MerchantRuleRow = MerchantRuleRow("croma", "croma", "shopping", 1L)
        val otherRule: MerchantRuleRow = MerchantRuleRow("specific", "ignored", "bills", 2L, "cp-1")
        val inputRules: List<MerchantRuleRow> = listOf(inputRule, otherRule)
        val inputItems: List<TransactionInboxItem> = listOf(
            item("waiting", "Croma Store"),
            item("reviewed", "Croma Store", isReviewed = true),
            item("specific", "Croma Store", counterpartyId = "cp-1"),
            item("other", "Other Shop")
        )

        val actualMatches: Int = RuleMatchCounts.waitingInbox(inputRule, inputRules, inputItems)

        assertEquals(1, actualMatches)
    }

    private fun item(
        id: String,
        merchantName: String,
        isReviewed: Boolean = false,
        counterpartyId: String? = null
    ): TransactionInboxItem {
        return TransactionInboxItem(
            alertId = id,
            transactionId = id,
            sourcePackage = "test",
            title = "Alert",
            text = "Payment",
            postedAtEpochMs = 1L,
            sourceBankCode = null,
            type = TransactionType.DEBIT,
            amountMinor = 100L,
            currencyCode = "INR",
            channel = TransactionChannel.UPI,
            instrumentType = "UNKNOWN",
            instrumentLastDigits = null,
            merchantName = merchantName,
            reference = null,
            confidence = 1.0,
            isReviewed = isReviewed,
            isPossibleDuplicate = false,
            hasParsedTransaction = true,
            counterpartyId = counterpartyId
        )
    }
}
