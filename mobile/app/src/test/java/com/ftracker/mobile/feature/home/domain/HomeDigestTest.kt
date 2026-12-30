package com.ftracker.mobile.feature.home.domain

import com.ftracker.mobile.feature.home.presentation.HomeMoney
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.insights.domain.SpendScope
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import java.time.LocalDate
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeDigestTest {
    private val july: SpendPeriod = SpendPeriod.CalendarMonth(2026, 7)

    @Test
    fun runningSpendAccumulatesPerIstDayWithSpendRules(): Unit {
        val rows: List<TransactionEntity> = listOf(
            txn("refund-first", 50_00L, day = 1, type = "CREDIT", tagsJson = """["refund"]"""),
            txn("a", 300_00L, day = 2),
            txn("income", 900_00L, day = 2, type = "CREDIT"),
            txn("unreviewed", 700_00L, day = 3, isReviewed = false),
            txn("previous-month", 400_00L, day = 0),
            txn("b", 100_00L, day = 3),
            txn("future", 20_00L, day = 9)
        )
        val series: List<Long> = HomeDigest.runningSpend(
            rows, emptyList(), SpendScope.Combined, july, LocalDate.of(2026, 7, 4)
        )
        assertEquals(listOf(0L, 250_00L, 350_00L, 370_00L), series)
    }

    @Test
    fun runningSpendIsEmptyBeforeThePeriodStarts(): Unit {
        val series: List<Long> = HomeDigest.runningSpend(
            emptyList(), emptyList(), SpendScope.Combined, july, LocalDate.of(2026, 6, 30)
        )
        assertTrue(series.isEmpty())
    }

    @Test
    fun moneyDropsOnlyZeroPaise(): Unit {
        val locale: Locale = Locale("en", "IN")
        assertEquals("₹486", HomeMoney.format(486_00L, locale = locale))
        assertEquals("₹486.50", HomeMoney.format(486_50L, locale = locale))
    }

    @Test
    fun repeatStreakNeedsThreeInARowOfOneMerchantAndCategory(): Unit {
        fun dining(id: String, day: Int, category: String = "dining"): TransactionEntity =
            txn(id, 100_00L, day = day).copy(categoryId = category)
        val twoSinceChange: List<TransactionEntity> = listOf(
            dining("a", 1), dining("b", 2, "other"), dining("c", 3), dining("d", 4)
        )
        assertNull(RepeatStreak.longest(twoSinceChange))
        assertEquals(RepeatStreak("dining", 3), RepeatStreak.longest(twoSinceChange + dining("e", 5)))
    }

    @Test
    fun discardedRowsStopWaitingWhileReviewedRowsStay(): Unit {
        val rows: List<TransactionEntity> = listOf(
            txn("approved", 100_00L, day = 1),
            txn("waiting", 100_00L, day = 1, isReviewed = false),
            txn("discarded", 100_00L, day = 1, isReviewed = false)
        )
        assertEquals(
            listOf("approved", "waiting"),
            HomeDigest.withoutDiscarded(rows, setOf("waiting")).map { row -> row.id }
        )
    }

    /** [day] is the day of July 2026 at noon IST; 0 is 30 June. */
    private fun txn(
        id: String,
        amountMinor: Long,
        day: Int,
        type: String = "DEBIT",
        tagsJson: String? = null,
        isReviewed: Boolean = true
    ): TransactionEntity {
        val occurredAtEpochMs: Long = LocalDate.of(2026, 7, 1).plusDays(day - 1L).atTime(12, 0)
            .atZone(SpendPeriod.IST).toInstant().toEpochMilli()
        return TransactionEntity(
            id = id,
            sourceAlertId = "alert-$id",
            sourceBankCode = "HDFC",
            type = type,
            amountMinor = amountMinor,
            currencyCode = "INR",
            channel = "UPI",
            instrumentType = "CREDIT_CARD",
            instrumentLastDigits = "1234",
            merchantName = "M",
            reference = null,
            availableBalanceMinor = null,
            confidence = 1.0,
            occurredAtEpochMs = occurredAtEpochMs,
            createdAtEpochMs = occurredAtEpochMs,
            updatedAtEpochMs = occurredAtEpochMs,
            deletedAtEpochMs = null,
            isReviewed = isReviewed,
            possibleDuplicateOfId = null,
            categoryId = null,
            accountId = null,
            transferCounterpartyAccountId = null,
            tagsJson = tagsJson
        )
    }
}
