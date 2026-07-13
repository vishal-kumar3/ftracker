package com.ftracker.mobile.feature.notifications.presentation

import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem

data class NotificationsUiState(
    val isListenerEnabled: Boolean = false,
    val items: List<TransactionInboxItem> = emptyList(),
    val accounts: List<com.ftracker.mobile.feature.accounts.data.local.AccountEntity> = emptyList(),
    val isExporting: Boolean = false
)
