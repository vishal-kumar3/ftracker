package com.ftracker.mobile.feature.transactions.domain

import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetRow
import com.ftracker.mobile.feature.home.domain.PeriodSpend
import com.ftracker.mobile.feature.insights.domain.SpendBreakdown
import com.ftracker.mobile.feature.insights.domain.SpendFilter
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import java.time.Instant
import java.time.YearMonth

data class ApprovalPreview(
    val month: YearMonth,
    val monthSpendAfterMinor: Long,
    val categorySpentAfterMinor: Long,
    val budgetMinor: Long?
) {
    companion object {
        /** How much approving [candidate] adds to (or, for a refund, takes from) that month's spend. */
        fun monthSpendDeltaMinor(
            transactions: List<TransactionEntity>,
            candidate: TransactionEntity,
            preview: ApprovalPreview,
            nowEpochMs: Long
        ): Long {
            // A deleted candidate contributes nothing, which gives the month total without it.
            val before: ApprovalPreview = calculate(
                transactions = transactions,
                candidate = candidate.copy(deletedAtEpochMs = 1L),
                categoryId = null,
                categoryBudgets = emptyList(),
                nowEpochMs = nowEpochMs
            )
            return preview.monthSpendAfterMinor - before.monthSpendAfterMinor
        }

        fun calculate(
            transactions: List<TransactionEntity>,
            candidate: TransactionEntity,
            categoryId: String?,
            categoryBudgets: List<CategoryBudgetRow>,
            nowEpochMs: Long
        ): ApprovalPreview {
            val nowMonth: YearMonth = YearMonth.from(Instant.ofEpochMilli(nowEpochMs).atZone(SpendPeriod.IST))
            val candidateMonth: YearMonth =
                YearMonth.from(Instant.ofEpochMilli(candidate.occurredAtEpochMs).atZone(SpendPeriod.IST))
            val month: YearMonth = if (candidateMonth == nowMonth) nowMonth else candidateMonth
            val monthStartEpochMs: Long = month.atDay(1).atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()
            val monthEndEpochMs: Long = month.plusMonths(1).atDay(1).atStartOfDay(SpendPeriod.IST)
                .toInstant().toEpochMilli()
            // Approving a proposed own transfer files it as TRANSFER, so it must not preview as spend.
            val isProposedTransfer: Boolean = !candidate.isReviewed && candidate.transferCounterpartyAccountId != null
            val approvedCandidate: TransactionEntity = candidate.copy(
                type = if (isProposedTransfer) "TRANSFER" else candidate.type,
                isReviewed = true,
                possibleDuplicateOfId = null,
                categoryId = categoryId
            )
            val previewRows: List<TransactionEntity> =
                transactions.filterNot { row -> row.id == candidate.id } + approvedCandidate
            val monthSpendAfterMinor: Long = PeriodSpend.forCurrentMonth(
                transactions = previewRows,
                accounts = emptyList(),
                statements = emptyList(),
                budgetTotalMinor = 0L,
                nowEpochMs = monthStartEpochMs
            ).spendMinor
            val categorySpentAfterMinor: Long = if (categoryId == null) {
                0L
            } else {
                previewRows.asSequence()
                    .filter { row ->
                        row.occurredAtEpochMs >= monthStartEpochMs &&
                            row.occurredAtEpochMs < monthEndEpochMs &&
                            row.categoryId == categoryId
                    }
                    .sumOf { row -> SpendFilter.contributionMinor(row) }
                    .coerceAtLeast(0L)
            }
            val budgetMinor: Long? =
                categoryId?.let { id -> categoryBudgets.firstOrNull { row -> row.categoryId == id }?.amountMinor }
            return ApprovalPreview(month, monthSpendAfterMinor, categorySpentAfterMinor, budgetMinor)
        }
    }
}

fun categoryStreak(
    transactions: List<TransactionEntity>,
    merchantName: String,
    categoryId: String
): Int {
    val merchantKey: String = SpendBreakdown.merchantKey(merchantName)
    return transactions.count { row ->
        row.isReviewed &&
            row.deletedAtEpochMs == null &&
            row.categoryId == categoryId &&
            SpendBreakdown.merchantKey(row.merchantName) == merchantKey
    }
}
