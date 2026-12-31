package com.ftracker.mobile.feature.spends.presentation

import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals

class SpendsListBuilderTest {
    @Test
    fun groupsRowsAtIstMidnight(): Unit {
        val rows: List<TransactionEntity> = listOf(
            transaction("before", ist(2026, 3, 1, 23, 59), amountMinor = 1_000L),
            transaction("after", ist(2026, 3, 2, 0, 1), amountMinor = 2_000L)
        )
        val result: SpendsListResult = SpendsListBuilder.build(
            transactions = rows,
            accounts = emptyList(),
            categories = emptyList(),
            query = "",
            filters = SpendsFilters(SpendsRange.Month(YearMonth.of(2026, 3))),
            nowEpochMs = ist(2026, 3, 2, 12, 0)
        )
        assertEquals(
            listOf(LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 1)),
            result.sections.map { section -> section.date }
        )
        assertEquals(3_000L, result.spendMinor)
    }

    @Test
    fun amountSearchSpansMonthsAndKeepsCategoryFilter(): Unit {
        val rows: List<TransactionEntity> = listOf(
            transaction(
                "march",
                ist(2026, 3, 2, 1, 0),
                categoryId = "dining",
                amountMinor = 123_450L
            ),
            transaction(
                "february",
                ist(2026, 2, 5, 1, 0),
                categoryId = "shopping",
                amountMinor = 123_450L
            )
        )
        val filters: SpendsFilters = SpendsFilters(
            range = SpendsRange.Month(YearMonth.of(2026, 1)),
            categoryId = "dining"
        )
        val result: SpendsListResult = SpendsListBuilder.build(
            transactions = rows,
            accounts = emptyList(),
            categories = listOf(
                LedgerCategory("dining", "Dining", 0, true, 1L),
                LedgerCategory("shopping", "Shopping", 1, true, 1L)
            ),
            query = "₹1,234.50",
            filters = filters,
            nowEpochMs = ist(2026, 3, 10, 12, 0)
        )
        assertEquals(1, result.rowCount)
        assertEquals(listOf(YearMonth.of(2026, 3)), result.sections.mapNotNull { it.month })
        assertEquals(123_450L, result.spendMinor)
    }

    @Test
    fun searchMatchingOnlyTransfersSaysNotCountedInsteadOfZeroSpend(): Unit {
        val rows: List<TransactionEntity> = listOf(
            transaction("move", ist(2026, 3, 2, 1, 0), amountMinor = 2_000_000L, type = "TRANSFER")
        )
        val result: SpendsListResult = SpendsListBuilder.build(
            transactions = rows,
            accounts = emptyList(),
            categories = emptyList(),
            query = "Sample",
            filters = SpendsFilters(SpendsRange.Month(YearMonth.of(2026, 3))),
            nowEpochMs = ist(2026, 3, 10, 12, 0)
        )
        assertEquals(1, result.rowCount)
        assertEquals(SpendsSearchSummary.TRANSFERS_ONLY, result.searchSummary)
    }

    @Test
    fun searchWithSpendKeepsTheAmountSummary(): Unit {
        val rows: List<TransactionEntity> = listOf(
            transaction("move", ist(2026, 3, 2, 1, 0), amountMinor = 2_000_000L, type = "TRANSFER"),
            transaction("coffee", ist(2026, 3, 3, 1, 0), amountMinor = 25_000L)
        )
        val result: SpendsListResult = SpendsListBuilder.build(
            transactions = rows,
            accounts = emptyList(),
            categories = emptyList(),
            query = "Sample",
            filters = SpendsFilters(SpendsRange.Month(YearMonth.of(2026, 3))),
            nowEpochMs = ist(2026, 3, 10, 12, 0)
        )
        assertEquals(SpendsSearchSummary.SPEND, result.searchSummary)
    }

    private fun ist(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        LocalDate.of(year, month, day).atTime(hour, minute).atZone(SpendPeriod.IST).toInstant().toEpochMilli()

    private fun transaction(
        id: String,
        occurredAtEpochMs: Long,
        categoryId: String? = null,
        amountMinor: Long,
        type: String = "DEBIT"
    ): TransactionEntity = TransactionEntity(
        id = id,
        sourceAlertId = "alert-$id",
        sourceBankCode = "HDFC",
        type = type,
        amountMinor = amountMinor,
        currencyCode = "INR",
        channel = "UPI",
        instrumentType = "UNKNOWN",
        instrumentLastDigits = null,
        merchantName = "Sample merchant",
        reference = null,
        availableBalanceMinor = null,
        confidence = 1.0,
        occurredAtEpochMs = occurredAtEpochMs,
        createdAtEpochMs = occurredAtEpochMs,
        updatedAtEpochMs = occurredAtEpochMs,
        deletedAtEpochMs = null,
        isReviewed = true,
        possibleDuplicateOfId = null,
        categoryId = categoryId,
        accountId = null,
        transferCounterpartyAccountId = null
    )
}
