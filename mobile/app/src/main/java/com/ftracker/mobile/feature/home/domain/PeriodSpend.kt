package com.ftracker.mobile.feature.home.domain

import com.ftracker.mobile.core.transactions.MoneyInSignals
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.domain.AccountMetrics
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

enum class PeriodSpendComparison {
    BUDGET,
    AVAILABLE,
    NONE
}

data class PeriodSpendSummary(
    val spendMinor: Long,
    val comparisonMinor: Long?,
    val comparison: PeriodSpendComparison,
    val monthLabel: String,
    val remainingMinor: Long? = null
)

object PeriodSpend {
    fun forCurrentMonth(
        transactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        statements: List<CardStatementEntity>,
        budgetTotalMinor: Long,
        nowEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): PeriodSpendSummary {
        val nowDate: LocalDate = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate()
        val startMs: Long = nowDate.withDayOfMonth(1)
            .atStartOfDay(zoneId)
            .toInstant()
            .toEpochMilli()
        val endMs: Long = nowDate.withDayOfMonth(1)
            .plusMonths(1)
            .atStartOfDay(zoneId)
            .toInstant()
            .toEpochMilli()
        var spendMinor: Long = 0L
        for (row: TransactionEntity in transactions) {
            if (
                row.deletedAtEpochMs != null ||
                !row.isReviewed ||
                row.possibleDuplicateOfId != null ||
                row.occurredAtEpochMs < startMs ||
                row.occurredAtEpochMs >= endMs
            ) {
                continue
            }
            when (row.type) {
                "DEBIT" -> if (!isNonSpendDebit(row)) {
                    spendMinor += row.amountMinor
                }
                "CREDIT" -> if (isSpendOffsetCredit(row)) {
                    spendMinor -= row.amountMinor
                }
            }
        }
        spendMinor = spendMinor.coerceAtLeast(0L)
        if (budgetTotalMinor > 0L) {
            return PeriodSpendSummary(
                spendMinor = spendMinor,
                comparisonMinor = budgetTotalMinor,
                comparison = PeriodSpendComparison.BUDGET,
                monthLabel = monthLabel(nowDate),
                remainingMinor = budgetTotalMinor - spendMinor
            )
        }
        var availableTotal: Long = 0L
        var hasAvailable: Boolean = false
        for (account: AccountEntity in accounts) {
            if (!account.isApproved || account.isArchived || account.deletedAtEpochMs != null) {
                continue
            }
            val available: Long? = AccountMetrics.forAccount(account, statements, transactions)
                .availableMinor
            if (available != null) {
                availableTotal += available
                hasAvailable = true
            }
        }
        if (hasAvailable) {
            return PeriodSpendSummary(
                spendMinor = spendMinor,
                comparisonMinor = availableTotal,
                comparison = PeriodSpendComparison.AVAILABLE,
                monthLabel = monthLabel(nowDate)
            )
        }
        return PeriodSpendSummary(
            spendMinor = spendMinor,
            comparisonMinor = null,
            comparison = PeriodSpendComparison.NONE,
            monthLabel = monthLabel(nowDate)
        )
    }

    private fun monthLabel(date: LocalDate): String {
        return date.month.name.lowercase(Locale.ROOT).replaceFirstChar { ch ->
            ch.titlecase(Locale.ROOT)
        }
    }

    private fun isSpendOffsetCredit(row: TransactionEntity): Boolean {
        val tags: List<String> = TransactionTags.decode(row.tagsJson)
        return tags.contains(MoneyInSignals.TAG_REFUND) ||
            tags.contains(MoneyInSignals.TAG_CASHBACK)
    }

    private fun isNonSpendDebit(row: TransactionEntity): Boolean {
        val tags: List<String> = TransactionTags.decode(row.tagsJson)
        return tags.contains(MoneyInSignals.TAG_REPAYMENT) ||
            tags.contains(MoneyInSignals.TAG_BILL_PAYMENT)
    }
}
