package com.ftracker.mobile.feature.transactions.domain

import com.ftracker.mobile.core.transactions.TransactionAlertInput
import com.ftracker.mobile.core.transactions.TransactionParseResult
import kotlinx.coroutines.flow.Flow

interface TransactionInboxRepository {
    fun observeInbox(): Flow<List<TransactionInboxItem>>
    suspend fun capture(input: TransactionAlertInput, result: TransactionParseResult): Unit
    suspend fun approve(transactionId: String): Unit
    suspend fun editAndApprove(update: TransactionCandidateUpdate): Unit
    suspend fun reject(transactionId: String): Unit
}
