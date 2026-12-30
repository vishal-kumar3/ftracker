package com.ftracker.mobile.feature.home.domain

import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import java.time.LocalDate
import java.time.YearMonth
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

    @Test
    fun amountSearchAcceptsRupeesAndFormattedRupees(): Unit {
        val rows: List<TransactionEntity> = listOf(
            txn("whole", "A", ist(2026, 7, 1, 10, 0), amountMinor = 34_900L),
            txn("paise", "B", ist(2026, 7, 2, 10, 0), amountMinor = 34_950L),
            txn("grouped", "C", ist(2026, 7, 3, 10, 0), amountMinor = 120_000L)
        )
        fun matchingIds(query: String): List<String> =
            HomeLedgerItems.forPeriod(rows, query, 0L, Long.MAX_VALUE).map { row -> row.id }
        assertEquals(listOf("whole"), matchingIds("349"))
        assertEquals(listOf("paise"), matchingIds("349.50"))
        assertEquals(listOf("grouped"), matchingIds("₹1,200"))
    }

    @Test
    fun monthsWithRowsAreDistinctAndNewestFirstInIst(): Unit {
        val rows: List<TransactionEntity> = listOf(
            txn("july-late", "A", ist(2026, 7, 31, 23, 30)),
            txn("august-early", "B", ist(2026, 8, 1, 0, 30)),
            txn("august-again", "C", ist(2026, 8, 15, 10, 0)),
            txn("unreviewed", "D", ist(2026, 9, 1, 0, 0), isReviewed = false)
        )
        assertEquals(
            listOf(YearMonth.of(2026, 8), YearMonth.of(2026, 7)),
            HomeLedgerItems.monthsWithRows(rows)
        )
    }

    private fun ist(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        LocalDate.of(y, m, d).atTime(h, min).atZone(SpendPeriod.IST).toInstant().toEpochMilli()

    private fun txn(
        id: String,
        merchantName: String,
        occurredAtEpochMs: Long,
        isReviewed: Boolean = true,
        categoryId: String? = null,
        amountMinor: Long = 500_00L
    ): TransactionEntity {
        return TransactionEntity(
            id = id,
            sourceAlertId = "alert-$id",
            sourceBankCode = "HDFC",
            type = "DEBIT",
            amountMinor = amountMinor,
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
