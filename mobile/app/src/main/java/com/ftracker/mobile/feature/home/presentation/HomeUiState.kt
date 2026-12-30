package com.ftracker.mobile.feature.home.presentation

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.DueTimelineItem
import com.ftracker.mobile.feature.home.domain.HomeDigest
import com.ftracker.mobile.feature.home.domain.PeriodSpendSummary
import com.ftracker.mobile.feature.home.domain.RepeatStreak
import com.ftracker.mobile.feature.insights.domain.CardCycleRow
import com.ftracker.mobile.feature.insights.domain.ResolvedSpendChoice
import com.ftracker.mobile.feature.insights.domain.Insight
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.insights.domain.SpendBridge
import com.ftracker.mobile.feature.insights.domain.SpendChoice
import com.ftracker.mobile.feature.insights.domain.SpendComparisonResult
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetRow

data class HomeNextDue(
    val accountDisplayName: String,
    val outstandingMinor: Long,
    val dueDateEpochMs: Long,
    val currencyCode: String,
    val isOverdue: Boolean = false
)

data class HomeUiState(
    val isListenerEnabled: Boolean = false,
    val isCaptureLikelyAlive: Boolean = true,
    val pendingCount: Int = 0,
    val dueAttentionCount: Int = 0,
    val nextDue: HomeNextDue? = null,
    val ledgerQuery: String = "",
    val ledgerItems: List<TransactionInboxItem> = emptyList(),
    val accounts: List<AccountEntity> = emptyList(),
    val dueTimelineItems: List<DueTimelineItem> = emptyList(),
    val mostUrgentAccountId: String? = null,
    val accountSpendMinor: Map<String, Long> = emptyMap(),
    val categories: List<LedgerCategory> = emptyList(),
    val categoryBudgets: List<CategoryBudgetRow> = emptyList(),
    val periodSpend: PeriodSpendSummary? = null,
    val nowEpochMs: Long = 0L,
    val spendChoice: SpendChoice = SpendChoice(),
    val resolvedChoice: ResolvedSpendChoice? = null,
    val comparison: SpendComparisonResult? = null,
    val bridge: SpendBridge? = null,
    val insights: List<Insight> = emptyList(),
    /** Transactions behind [insights], by id. */
    val insightRows: Map<String, TransactionEntity> = emptyMap(),
    /** Set when the spend scope is one account: its display name. */
    val scopeName: String? = null,
    val periodName: String = "",
    val scopeAccounts: List<AccountEntity> = emptyList(),
    /** Resolved statement day per scope-able account (credit cards with a known day only). */
    val statementDays: Map<String, Int> = emptyMap(),
    val cardCycles: List<CardCycleRow> = emptyList(),
    val cyclelessCards: List<AccountEntity> = emptyList(),
    /** Figures behind the Home deck, rows and bills sheet. */
    val digest: HomeDigest = HomeDigest(),
    val approvedTodayCount: Int = 0,
    val removedTodayCount: Int = 0,
    val isAutoApproveEnabled: Boolean = true,
    val repeatStreak: RepeatStreak? = null,
    /** False until there is at least one transaction, reviewed or waiting. */
    val hasTransactions: Boolean = true,
    val isBatteryUnrestricted: Boolean = true
)
