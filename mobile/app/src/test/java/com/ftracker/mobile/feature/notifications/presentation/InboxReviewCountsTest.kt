package com.ftracker.mobile.feature.notifications.presentation

import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import kotlin.test.Test
import kotlin.test.assertEquals

class InboxReviewCountsTest {
    @Test
    fun fromSeparatesParsedAndNeedsTeachingAlerts(): Unit {
        val inputItems: List<TransactionInboxItem> = listOf(
            item(alertId = "parsed-1", isParsed = true),
            item(alertId = "parsed-2", isParsed = true),
            item(alertId = "parsed-3", isParsed = true),
            item(alertId = "unparsed-1", isParsed = false),
            item(alertId = "unparsed-2", isParsed = false),
            item(alertId = "reviewed", isParsed = true, isReviewed = true)
        )
        val actualCounts: InboxReviewCounts = InboxReviewCounts.from(inputItems)
        val expectedCounts: InboxReviewCounts = InboxReviewCounts(parsedToCheck = 3, needsTeaching = 2)
        assertEquals(expectedCounts, actualCounts)
    }

    private fun item(
        alertId: String,
        isParsed: Boolean,
        isReviewed: Boolean = false
    ): TransactionInboxItem {
        return TransactionInboxItem(
            alertId = alertId,
            transactionId = alertId.takeIf { isParsed },
            sourcePackage = "bank.app",
            title = "Sample",
            text = "body",
            postedAtEpochMs = 0L,
            sourceBankCode = "AXIS",
            type = TransactionType.DEBIT,
            amountMinor = 100L.takeIf { isParsed },
            currencyCode = "INR",
            channel = null,
            instrumentType = "BANK",
            instrumentLastDigits = null,
            accountDisplayName = null,
            merchantName = null,
            reference = null,
            confidence = null,
            isReviewed = isReviewed,
            isPossibleDuplicate = false,
            hasParsedTransaction = isParsed,
            isDuplicateOfReviewed = false
        )
    }
}
