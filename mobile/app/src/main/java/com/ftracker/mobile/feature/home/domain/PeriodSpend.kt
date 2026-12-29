package com.ftracker.mobile.feature.home.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.domain.AccountMetrics
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.insights.domain.SpendBreakdown
import com.ftracker.mobile.feature.insights.domain.SpendFilter
import com.ftracker.mobile.feature.insights.domain.SpendScope
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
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
    val remainingMinor: Long? = null,
    /** Set when the monthly cap was prorated for a non-calendar-month period. */
    val proratedDays: Int? = null
)

object PeriodSpend {
    fun forCurrentMonth(
        transactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        statements: List<CardStatementEntity>,
        budgetTotalMinor: Long,
        nowEpochMs: Long,
        zoneId: ZoneId = SpendPeriod.IST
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
                row.occurredAtEpochMs < startMs ||
                row.occurredAtEpochMs >= endMs
            ) {
                continue
            }
            spendMinor += SpendFilter.contributionMinor(row)
        }
        return summarize(
            transactions, accounts, statements,
            spendMinor.coerceAtLeast(0L), budgetTotalMinor, monthLabel(nowDate), null
        )
    }

    /**
     * Hero summary for any [SpendPeriod]. [spendMinor] comes from SpendBreakdown (net). Combined: the monthly
     * cap is prorated by period length for anything but a calendar month. One-account scope never uses the
     * combined category budget: a credit card compares against its own available credit, anything else has none.
     */
    fun forPeriod(
        transactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        statements: List<CardStatementEntity>,
        spendMinor: Long,
        monthlyBudgetMinor: Long,
        period: SpendPeriod,
        label: String,
        scope: SpendScope = SpendScope.Combined,
        scopeAccount: AccountEntity? = null
    ): PeriodSpendSummary {
        if (scope is SpendScope.Account) {
            return forAccount(transactions, statements, spendMinor, label, scopeAccount)
        }
        if (scope is SpendScope.Selected) {
            return PeriodSpendSummary(
                spendMinor = spendMinor,
                comparisonMinor = null,
                comparison = PeriodSpendComparison.NONE,
                monthLabel = label
            )
        }
        val isProrated: Boolean = period !is SpendPeriod.CalendarMonth && monthlyBudgetMinor > 0L
        // ponytail: a "month" for proration is a flat 30 days; swap for per-month lengths if that drifts.
        val cap: Long = if (isProrated) monthlyBudgetMinor * period.dayCount / PRORATE_DAYS else monthlyBudgetMinor
        return summarize(
            transactions, accounts, statements, spendMinor, cap, label,
            if (isProrated) period.dayCount else null
        )
    }

    /** Hero total: the whole period, so it matches the ledger list (the comparison card stops at today). */
    fun fullPeriodSpendMinor(
        transactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        period: SpendPeriod,
        scope: SpendScope = SpendScope.Combined,
        hideInvestments: Boolean = false
    ): Long = SpendBreakdown.compute(
        transactions, accounts, scope, period.startEpochMs, period.endEpochMs, hideInvestments
    ).netMinor

    private const val PRORATE_DAYS: Int = 30

    /** [account] is the scoped account; AccountMetrics yields available only for a credit card with a limit. */
    private fun forAccount(
        transactions: List<TransactionEntity>,
        statements: List<CardStatementEntity>,
        spendMinor: Long,
        label: String,
        account: AccountEntity?
    ): PeriodSpendSummary {
        val available: Long? = account?.let { row: AccountEntity ->
            AccountMetrics.forAccount(row, statements, transactions).availableMinor
        }
        return PeriodSpendSummary(
            spendMinor = spendMinor,
            comparisonMinor = available,
            comparison = if (available != null) PeriodSpendComparison.AVAILABLE else PeriodSpendComparison.NONE,
            monthLabel = label
        )
    }

    private fun summarize(
        transactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        statements: List<CardStatementEntity>,
        spendMinor: Long,
        budgetTotalMinor: Long,
        label: String,
        proratedDays: Int?
    ): PeriodSpendSummary {
        if (budgetTotalMinor > 0L) {
            return PeriodSpendSummary(
                spendMinor = spendMinor,
                comparisonMinor = budgetTotalMinor,
                comparison = PeriodSpendComparison.BUDGET,
                monthLabel = label,
                remainingMinor = budgetTotalMinor - spendMinor,
                proratedDays = proratedDays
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
                monthLabel = label
            )
        }
        return PeriodSpendSummary(
            spendMinor = spendMinor,
            comparisonMinor = null,
            comparison = PeriodSpendComparison.NONE,
            monthLabel = label
        )
    }

    private fun monthLabel(date: LocalDate): String {
        return date.month.name.lowercase(Locale.ROOT).replaceFirstChar { ch ->
            ch.titlecase(Locale.ROOT)
        }
    }
}
