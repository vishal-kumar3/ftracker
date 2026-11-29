package com.ftracker.mobile.feature.home.presentation

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.home.domain.PeriodSpendSummary
import com.ftracker.mobile.feature.insights.domain.ResolvedSpendChoice
import com.ftracker.mobile.feature.insights.domain.SpendChoice
import com.ftracker.mobile.feature.insights.domain.SpendComparisonResult
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem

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
    val categories: List<LedgerCategory> = emptyList(),
    val periodSpend: PeriodSpendSummary? = null,
    val nowEpochMs: Long = 0L,
    val spendChoice: SpendChoice = SpendChoice(),
    val resolvedChoice: ResolvedSpendChoice? = null,
    val comparison: SpendComparisonResult? = null
)
