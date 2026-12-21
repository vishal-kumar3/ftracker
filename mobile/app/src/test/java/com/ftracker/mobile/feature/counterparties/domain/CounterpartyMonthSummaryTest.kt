package com.ftracker.mobile.feature.counterparties.domain

import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class CounterpartyMonthSummaryTest {
    @Test
    fun sumsThisIstMonthReviewedDebitAndCredit(): Unit {
        val nowEpochMs: Long = ist(2026, 7, 15, 12, 0)
        val actual: CounterpartyMonthTotals = CounterpartyMonthSummary.forCurrentIstMonth(
            transactions = listOf(
                txn("debit", "DEBIT", 135_700L, ist(2026, 7, 12, 10, 0)),
                txn("credit", "CREDIT", 45_000L, ist(2026, 7, 13, 11, 0))
            ),
            counterpartyId = "cp-sample",
            nowEpochMs = nowEpochMs
        )
        assertEquals(135_700L, actual.debitMinor)
        assertEquals(45_000L, actual.creditMinor)
    }
    @Test
    fun skipsUnreviewedDeletedDuplicatesAndOtherMonths(): Unit {
        val nowEpochMs: Long = ist(2026, 7, 15, 12, 0)
        val actual: CounterpartyMonthTotals = CounterpartyMonthSummary.forCurrentIstMonth(
            transactions = listOf(
                txn("keep", "DEBIT", 135_700L, ist(2026, 7, 12, 10, 0)),
                txn("pending", "DEBIT", 99_900L, ist(2026, 7, 12, 10, 0), isReviewed = false),
                txn("deleted", "DEBIT", 88_800L, ist(2026, 7, 12, 10, 0), deletedAtEpochMs = nowEpochMs),
                txn("dup", "DEBIT", 77_700L, ist(2026, 7, 12, 10, 0), possibleDuplicateOfId = "keep"),
                txn("june", "DEBIT", 66_600L, ist(2026, 6, 30, 23, 30)),
                txn("august", "CREDIT", 55_500L, ist(2026, 8, 1, 0, 30)),
                txn("other-cp", "DEBIT", 44_400L, ist(2026, 7, 12, 10, 0), counterpartyId = "cp-other"),
                txn("late-july", "DEBIT", 1_357L, ist(2026, 7, 31, 23, 30))
            ),
            counterpartyId = "cp-sample",
            nowEpochMs = nowEpochMs
        )
        assertEquals(137_057L, actual.debitMinor)
        assertEquals(0L, actual.creditMinor)
    }
    private fun ist(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        LocalDate.of(year, month, day)
            .atTime(LocalTime.of(hour, minute))
            .atZone(SpendPeriod.IST)
            .toInstant()
            .toEpochMilli()
    private fun txn(
        id: String,
        type: String,
        amountMinor: Long,
        occurredAtEpochMs: Long,
        isReviewed: Boolean = true,
        deletedAtEpochMs: Long? = null,
        possibleDuplicateOfId: String? = null,
        counterpartyId: String = "cp-sample"
    ): TransactionEntity {
        return TransactionEntity(
            id = id,
            sourceAlertId = "alert-$id",
            sourceBankCode = "HDFC",
            type = type,
            amountMinor = amountMinor,
            currencyCode = "INR",
            channel = "UPI",
            instrumentType = "BANK_ACCOUNT",
            instrumentLastDigits = "2468",
            merchantName = "SAMPLE SHOP",
            reference = null,
            availableBalanceMinor = null,
            confidence = 1.0,
            occurredAtEpochMs = occurredAtEpochMs,
            createdAtEpochMs = occurredAtEpochMs,
            updatedAtEpochMs = occurredAtEpochMs,
            deletedAtEpochMs = deletedAtEpochMs,
            isReviewed = isReviewed,
            possibleDuplicateOfId = possibleDuplicateOfId,
            categoryId = "shopping",
            accountId = null,
            transferCounterpartyAccountId = null,
            counterpartyId = counterpartyId
        )
    }
}
