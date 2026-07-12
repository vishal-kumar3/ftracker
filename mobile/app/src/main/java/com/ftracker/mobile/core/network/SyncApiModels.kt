package com.ftracker.mobile.core.network

import kotlinx.serialization.Serializable

@Serializable
data class HealthResponse(
    val status: String
)

@Serializable
data class SyncTransactionResponse(
    val id: String,
    val sourceBankCode: String?,
    val type: String,
    val amountMinor: Long,
    val currencyCode: String,
    val channel: String,
    val instrumentType: String,
    val instrumentLastDigits: String?,
    val merchantName: String?,
    val reference: String?,
    val availableBalanceMinor: Long?,
    val occurredAtEpochMs: Long,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?,
    val categoryId: String?
)

@Serializable
data class SyncTransactionsPageResponse(
    val items: List<SyncTransactionResponse>,
    val nextCursor: SyncCursorResponse?
)

@Serializable
data class SyncCursorResponse(
    val updatedAtEpochMs: Long,
    val id: String
)

@Serializable
data class CategoryUpdateRequest(
    val categoryId: String?,
    val updatedAtEpochMs: Long
)

@Serializable
data class DeleteTransactionRequest(
    val updatedAtEpochMs: Long
)

@Serializable
data class SyncMutationResponse(
    val id: String,
    val updatedAtEpochMs: Long
)

@Serializable
data class SyncConflictResponse(
    val id: String,
    val currentUpdatedAtEpochMs: Long
)

@Serializable
data class SyncErrorResponse(
    val error: String
)
