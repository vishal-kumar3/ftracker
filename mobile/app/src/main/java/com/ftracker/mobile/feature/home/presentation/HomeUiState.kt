package com.ftracker.mobile.feature.home.presentation

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.home.domain.PeriodSpendSummary
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem

data class HomeUiState(
    val isListenerEnabled: Boolean = false,
    val pendingCount: Int = 0,
    val dueAttentionCount: Int = 0,
    val recentItems: List<TransactionInboxItem> = emptyList(),
    val accounts: List<AccountEntity> = emptyList(),
    val periodSpend: PeriodSpendSummary? = null
)
