package com.ftracker.mobile.feature.accounts.presentation

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.domain.AccountGlanceMetrics
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity

data class CardDetailUiState(
    val isReady: Boolean = false,
    val account: AccountEntity? = null,
    val metrics: AccountGlanceMetrics? = null,
    val activity: List<TransactionEntity> = emptyList(),
    val statements: List<CardStatementEntity> = emptyList(),
    val estimatedRewardsMtdMinor: Long = 0L
)
