package com.ftracker.mobile.feature.home.domain

import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeLedgerItemsTest {
    @Test
    fun keepsReviewedCurrentMonthAndMatchesMerchantOrCategory(): Unit {
        val nowEpochMs: Long = 1_784_000_000_000L
        val zomato: TransactionEntity = txn(
            id = "z",
            merchantName = "ZOMATO",
            categoryId = "dining",
            occurredAtEpochMs = nowEpochMs
        )
        val lastMonth: TransactionEntity = txn(
            id = "old",
            merchantName = "ZOMATO",
            occurredAtEpochMs = nowEpochMs - 40L * 86_400_000L
        )
        val pending: TransactionEntity = txn(
            id = "p",
            merchantName = "ZOMATO",
            occurredAtEpochMs = nowEpochMs,
            isReviewed = false
        )
        val kirana: TransactionEntity = txn(
            id = "k",
            merchantName = "Kirana",
            categoryId = "groceries",
            occurredAtEpochMs = nowEpochMs - 1_000L
        )
        val actualAll: List<String> = HomeLedgerItems.forCurrentMonth(
            transactions = listOf(zomato, lastMonth, pending, kirana),
            query = "",
            nowEpochMs = nowEpochMs,
            zoneId = ZoneOffset.UTC
        ).map { row -> row.id }
        assertEquals(listOf("z", "k"), actualAll)
        val actualSearch: List<String> = HomeLedgerItems.forCurrentMonth(
            transactions = listOf(zomato, kirana),
            query = "Dining",
            nowEpochMs = nowEpochMs,
            zoneId = ZoneOffset.UTC,
            categoryLabels = mapOf("dining" to "Dining")
        ).map { row -> row.id }
        assertEquals(listOf("z"), actualSearch)
    }

    private fun txn(
        id: String,
        merchantName: String,
        occurredAtEpochMs: Long,
        isReviewed: Boolean = true,
        categoryId: String? = null
    ): TransactionEntity {
        return TransactionEntity(
            id = id,
            sourceAlertId = "alert-$id",
            sourceBankCode = "HDFC",
            type = "DEBIT",
            amountMinor = 500_00L,
            currencyCode = "INR",
            channel = "UPI",
            instrumentType = "UNKNOWN",
            instrumentLastDigits = null,
            merchantName = merchantName,
            reference = null,
            availableBalanceMinor = null,
            confidence = 1.0,
            occurredAtEpochMs = occurredAtEpochMs,
            createdAtEpochMs = occurredAtEpochMs,
            updatedAtEpochMs = occurredAtEpochMs,
            deletedAtEpochMs = null,
            isReviewed = isReviewed,
            possibleDuplicateOfId = null,
            categoryId = categoryId,
            accountId = null,
            transferCounterpartyAccountId = null
        )
    }
}
