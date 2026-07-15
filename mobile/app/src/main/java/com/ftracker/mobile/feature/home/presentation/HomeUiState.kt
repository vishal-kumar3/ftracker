package com.ftracker.mobile.feature.home.presentation

import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem

data class HomeUiState(
    val isListenerEnabled: Boolean = false,
    val pendingCount: Int = 0,
    val dueAttentionCount: Int = 0,
    val nextDueCardName: String? = null,
    val nextDueAmountMinor: Long? = null,
    val nextDueEpochMs: Long? = null,
    val recentItems: List<TransactionInboxItem> = emptyList()
)
