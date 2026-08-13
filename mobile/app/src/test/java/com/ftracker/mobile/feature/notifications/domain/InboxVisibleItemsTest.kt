package com.ftracker.mobile.feature.notifications.domain

import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import kotlin.test.Test
import kotlin.test.assertEquals

class InboxVisibleItemsTest {
    @Test
    fun from_keepsUnreviewedAndUnparsedDropsApproved(): Unit {
        val unparsed: TransactionInboxItem = sampleItem(
            alertId = "unparsed",
            isReviewed = false,
            hasParsedTransaction = false
        )
        val pending: TransactionInboxItem = sampleItem(
            alertId = "pending",
            isReviewed = false,
            hasParsedTransaction = true
        )
        val approved: TransactionInboxItem = sampleItem(
            alertId = "approved",
            isReviewed = true,
            hasParsedTransaction = true
        )
        val actual: List<String> = InboxVisibleItems.from(
            listOf(unparsed, pending, approved)
        ).map { item -> item.alertId }
        assertEquals(listOf("unparsed", "pending"), actual)
    }

    private fun sampleItem(
        alertId: String,
        isReviewed: Boolean,
        hasParsedTransaction: Boolean
    ): TransactionInboxItem {
        return TransactionInboxItem(
            alertId = alertId,
            transactionId = if (hasParsedTransaction) "tx-$alertId" else null,
            sourcePackage = "com.bank",
            title = "BANK",
            text = "alert",
            postedAtEpochMs = 1L,
            sourceBankCode = "HDFC",
            type = if (hasParsedTransaction) TransactionType.DEBIT else null,
            amountMinor = if (hasParsedTransaction) 100L else null,
            currencyCode = if (hasParsedTransaction) "INR" else null,
            channel = if (hasParsedTransaction) TransactionChannel.UPI else null,
            instrumentLastDigits = null,
            merchantName = null,
            reference = null,
            confidence = if (hasParsedTransaction) 0.9 else null,
            isReviewed = isReviewed,
            isPossibleDuplicate = false,
            hasParsedTransaction = hasParsedTransaction
        )
    }
}
