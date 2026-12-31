package com.ftracker.mobile.feature.transactions.domain

import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetRow
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals

class ApprovalPreviewTest {
    @Test
    fun previewsApprovalInCandidateMonthAndAppliesChosenCategory(): Unit {
        val july: Long = ist(2026, 7, 10)
        val candidate: TransactionEntity = txn(
            id = "candidate",
            amountMinor = 500_00L,
            occurredAtEpochMs = july,
            isReviewed = false,
            possibleDuplicateOfId = "existing",
            categoryId = "other",
            type = "CREDIT",
            tagsJson = """["refund"]"""
        )
        val existingDebit: TransactionEntity = txn(
            id = "debit",
            amountMinor = 1_000_00L,
            occurredAtEpochMs = july,
            categoryId = "dining"
        )
        val existingCashback: TransactionEntity = txn(
            id = "cashback",
            amountMinor = 100_00L,
            occurredAtEpochMs = july,
            categoryId = "other",
            type = "CREDIT",
            tagsJson = """["cashback"]"""
        )
        val billPayment: TransactionEntity = txn(
            id = "bill",
            amountMinor = 300_00L,
            occurredAtEpochMs = july,
            tagsJson = """["bill_payment"]"""
        )
        val preview: ApprovalPreview = ApprovalPreview.calculate(
            transactions = listOf(candidate, existingDebit, existingCashback, billPayment),
            candidate = candidate,
            categoryId = "dining",
            categoryBudgets = listOf(CategoryBudgetRow("dining", 800_00L, 1L)),
            nowEpochMs = ist(2026, 12, 30)
        )
        assertEquals(YearMonth.of(2026, 7), preview.month)
        assertEquals(400_00L, preview.monthSpendAfterMinor)
        assertEquals(500_00L, preview.categorySpentAfterMinor)
        assertEquals(800_00L, preview.budgetMinor)
    }

    @Test
    fun floorsNetAndCategorySpendAtZeroAndIgnoresUncountedTransactions(): Unit {
        val month: Long = ist(2026, 8, 5)
        val overRefund: TransactionEntity = txn(
            id = "refund",
            amountMinor = 200_00L,
            occurredAtEpochMs = month,
            type = "CREDIT",
            tagsJson = """["refund"]"""
        )
        val income: TransactionEntity = txn(
            id = "income",
            amountMinor = 900_00L,
            occurredAtEpochMs = month,
            type = "CREDIT"
        )
        val transfer: TransactionEntity = txn(
            id = "transfer",
            amountMinor = 800_00L,
            occurredAtEpochMs = month,
            type = "TRANSFER",
            tagsJson = """["own_transfer"]"""
        )
        val preview: ApprovalPreview = ApprovalPreview.calculate(
            transactions = listOf(overRefund, income, transfer),
            candidate = overRefund,
            categoryId = "dining",
            categoryBudgets = emptyList(),
            nowEpochMs = month
        )
        assertEquals(0L, preview.monthSpendAfterMinor)
        assertEquals(0L, preview.categorySpentAfterMinor)
        assertEquals(null, preview.budgetMinor)
    }

    @Test
    fun categoryStreakCountsReviewedLiveRowsByNormalizedMerchantAndCategory(): Unit {
        val time: Long = ist(2026, 9, 1)
        val rows: List<TransactionEntity> = listOf(
            txn("first", 100_00L, time, merchantName = "  CAFE  ", categoryId = "dining"),
            txn("second", 100_00L, time + 1, merchantName = "cafe", categoryId = "dining"),
            txn("pending", 100_00L, time + 2, merchantName = "Cafe", categoryId = "dining", isReviewed = false),
            txn("other-category", 100_00L, time + 3, merchantName = "Cafe", categoryId = "groceries"),
            txn("deleted", 100_00L, time + 4, merchantName = "Cafe", categoryId = "dining", deletedAtEpochMs = 5L)
        )
        assertEquals(2, categoryStreak(rows, "Cafe", "dining"))
    }

    @Test
    fun proposedOwnTransferDoesNotPreviewAsSpend(): Unit {
        val july: Long = ist(2026, 7, 10)
        val candidate: TransactionEntity = txn("proposed", 500_00L, july, isReviewed = false)
            .copy(transferCounterpartyAccountId = "own")
        val preview: ApprovalPreview = ApprovalPreview.calculate(
            transactions = listOf(candidate, txn("debit", 100_00L, july)),
            candidate = candidate,
            categoryId = "dining",
            categoryBudgets = emptyList(),
            nowEpochMs = july
        )
        assertEquals(100_00L, preview.monthSpendAfterMinor)
        assertEquals(0L, preview.categorySpentAfterMinor)
    }

    private fun ist(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atStartOfDay(java.time.ZoneId.of("Asia/Kolkata")).toInstant().toEpochMilli()

    private fun txn(
        id: String,
        amountMinor: Long,
        occurredAtEpochMs: Long,
        merchantName: String? = "Cafe",
        type: String = "DEBIT",
        categoryId: String? = null,
        tagsJson: String? = null,
        isReviewed: Boolean = true,
        possibleDuplicateOfId: String? = null,
        deletedAtEpochMs: Long? = null
    ): TransactionEntity = TransactionEntity(
        id = id,
        sourceAlertId = "alert-$id",
        sourceBankCode = null,
        type = type,
        amountMinor = amountMinor,
        currencyCode = "INR",
        channel = "MANUAL",
        instrumentType = "UNKNOWN",
        instrumentLastDigits = null,
        merchantName = merchantName,
        reference = null,
        availableBalanceMinor = null,
        confidence = 1.0,
        occurredAtEpochMs = occurredAtEpochMs,
        createdAtEpochMs = occurredAtEpochMs,
        updatedAtEpochMs = occurredAtEpochMs,
        deletedAtEpochMs = deletedAtEpochMs,
        isReviewed = isReviewed,
        possibleDuplicateOfId = possibleDuplicateOfId,
        categoryId = categoryId,
        accountId = null,
        transferCounterpartyAccountId = null,
        tagsJson = tagsJson
    )
}
