package com.ftracker.mobile.feature.home.domain

import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.TimeZone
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

    @Test
    fun defaultZoneIsIstAtMonthEdges(): Unit {
        val late: TransactionEntity = txn(id = "late", merchantName = "A", occurredAtEpochMs = ist(2026, 7, 31, 23, 30))
        val early: TransactionEntity = txn(id = "early", merchantName = "B", occurredAtEpochMs = ist(2026, 8, 1, 0, 30))
        fun ids(now: Long): List<String> =
            HomeLedgerItems.forCurrentMonth(listOf(late, early), "", now).map { row -> row.id }
        val saved: TimeZone = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC")) // prove the JVM zone is ignored
            assertEquals(listOf("late"), ids(ist(2026, 7, 15, 12, 0)))
            assertEquals(listOf("early"), ids(ist(2026, 8, 15, 12, 0)))
        } finally {
            TimeZone.setDefault(saved)
        }
    }

    private fun ist(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        LocalDate.of(y, m, d).atTime(h, min).atZone(SpendPeriod.IST).toInstant().toEpochMilli()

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
