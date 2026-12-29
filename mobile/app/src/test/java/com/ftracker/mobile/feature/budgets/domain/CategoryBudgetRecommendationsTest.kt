package com.ftracker.mobile.feature.budgets.domain

import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CategoryBudgetRecommendationsTest {
    @Test
    fun averagesOnlyFullMonthsWithCountableCategorySpend(): Unit {
        val nowEpochMs: Long = epoch("2026-12-15")
        val rows: List<TransactionEntity> = listOf(
            row("dining-sep", "dining", "2026-09-10", 10_000L),
            row("dining-oct", "dining", "2026-10-10", 30_000L),
            row("dining-nov", "dining", "2026-11-10", 70_000L),
            row("groceries-nov", "groceries", "2026-11-10", 12_500L),
            row("current-month", "dining", "2026-12-10", 1_000_000L),
            row("too-old", "dining", "2026-08-31", 1_000_000L),
            row("unreviewed", "groceries", "2026-11-10", 900_000L, isReviewed = false),
            row("duplicate", "groceries", "2026-10-10", 800_000L, possibleDuplicateOfId = "older"),
            row("deleted", "groceries", "2026-09-10", 700_000L, deletedAtEpochMs = 1L),
            row("refund", "dining", "2026-10-15", 600_000L, type = "CREDIT", tagsJson = "[\"refund\"]"),
            row("transfer", "dining", "2026-11-15", 500_000L, type = "TRANSFER")
        )
        val actual: Map<String, Long> = CategoryBudgetRecommendations.usualSpendMinor(rows, nowEpochMs)
        assertEquals(36_666L, actual["dining"])
        assertEquals(12_500L, actual["groceries"])
        assertEquals(setOf("dining", "groceries"), actual.keys)
    }

    @Test
    fun returnsNoRecommendationWithoutPriorMonthSpend(): Unit {
        val rows: List<TransactionEntity> = listOf(
            row("current-month", "dining", "2026-12-10", 1_000L),
            row("uncategorized", null, "2026-11-10", 1_000L)
        )
        assertTrue(CategoryBudgetRecommendations.usualSpendMinor(rows, epoch("2026-12-15")).isEmpty())
    }

    private fun epoch(date: String): Long = LocalDate.parse(date).atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()

    private fun row(
        id: String,
        categoryId: String?,
        date: String,
        amountMinor: Long,
        isReviewed: Boolean = true,
        possibleDuplicateOfId: String? = null,
        deletedAtEpochMs: Long? = null,
        type: String = "DEBIT",
        tagsJson: String? = null
    ): TransactionEntity = TransactionEntity(
        id = id,
        sourceAlertId = "alert-$id",
        sourceBankCode = "SAMPLE",
        type = type,
        amountMinor = amountMinor,
        currencyCode = "INR",
        channel = "UPI",
        instrumentType = "ACCOUNT",
        instrumentLastDigits = null,
        merchantName = "Sample merchant",
        reference = null,
        availableBalanceMinor = null,
        confidence = 1.0,
        occurredAtEpochMs = epoch(date),
        createdAtEpochMs = epoch(date),
        updatedAtEpochMs = epoch(date),
        deletedAtEpochMs = deletedAtEpochMs,
        isReviewed = isReviewed,
        possibleDuplicateOfId = possibleDuplicateOfId,
        categoryId = categoryId,
        accountId = null,
        transferCounterpartyAccountId = null,
        tagsJson = tagsJson
    )
}
