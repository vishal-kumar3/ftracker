package com.ftracker.mobile.feature.transactions.presentation

import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LedgerItemsTest {
    @Test
    fun ledgerItemKeepsNoteTagsAndTimeFlagSoTheEditDialogCanPrefillThem(): Unit {
        val row = TransactionEntity(
            id = "txn-1",
            sourceAlertId = "alert-1",
            sourceBankCode = "HDFC",
            type = "CREDIT",
            amountMinor = 123400L,
            currencyCode = "INR",
            channel = "CARD",
            instrumentType = "CREDIT_CARD",
            instrumentLastDigits = "1357",
            merchantName = null,
            reference = "AB12CD34EF56",
            availableBalanceMinor = null,
            confidence = 0.9,
            occurredAtEpochMs = 1_700_000_000_000L,
            createdAtEpochMs = 1_700_000_000_000L,
            updatedAtEpochMs = 1_700_000_000_000L,
            deletedAtEpochMs = null,
            isReviewed = true,
            possibleDuplicateOfId = null,
            categoryId = "repayment",
            accountId = null,
            transferCounterpartyAccountId = null,
            note = "card bill",
            tagsJson = "[\"repayment\"]",
            isTimeUnknown = true
        )
        val item: TransactionInboxItem = LedgerItems.fromEntity(row, emptyList())
        assertEquals("card bill", item.note)
        assertEquals(listOf("repayment"), item.tags)
        assertTrue(item.isTimeUnknown)
        assertEquals("txn-1", item.transactionId)
        assertEquals("repayment", item.categoryId)
    }
}
