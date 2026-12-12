package com.ftracker.mobile.feature.transactions.domain

import com.ftracker.mobile.feature.accounts.domain.StatementRewards

data class TransactionSyncCursor(
    val updatedAtEpochMs: Long = 0L,
    val id: String = ""
)

data class TransactionSyncItem(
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
    val categoryId: String?,
    val accountId: String?,
    val transferCounterpartyAccountId: String?,
    val descriptionRaw: String?,
    val note: String? = null,
    val tags: List<String> = emptyList(),
    val isPossibleDuplicate: Boolean = false,
    val counterpartyId: String? = null
)

data class TransactionSyncPage(
    val items: List<TransactionSyncItem>,
    val nextCursor: TransactionSyncCursor?
)

data class CounterpartyIdentifierSyncItem(
    val id: String,
    val idType: String,
    val normalizedValue: String,
    val source: String,
    val confidence: Double,
    val lastSeenAtEpochMs: Long
)

data class CounterpartySyncItem(
    val id: String,
    val kind: String,
    val displayName: String,
    val defaultCategoryId: String?,
    val identifiers: List<CounterpartyIdentifierSyncItem>,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?
)

data class CounterpartySyncPage(
    val items: List<CounterpartySyncItem>,
    val nextCursor: TransactionSyncCursor?
)

data class CategorySyncUpdate(
    val transactionId: String,
    val categoryId: String?,
    val updatedAtEpochMs: Long
)

data class AnnotationsSyncUpdate(
    val transactionId: String,
    val note: String?,
    val tags: List<String>,
    val updatedAtEpochMs: Long
)

data class DeleteSyncUpdate(
    val transactionId: String,
    val updatedAtEpochMs: Long
)

sealed interface SyncMutationResult {
    data class Applied(val updatedAtEpochMs: Long) : SyncMutationResult
    data class Conflict(val currentUpdatedAtEpochMs: Long) : SyncMutationResult
    data object NotFound : SyncMutationResult
    data object NotReviewable : SyncMutationResult
}

data class StatementImportTxn(
    val occurredAtEpochMs: Long,
    val type: String,
    val amountMinor: Long,
    val currencyCode: String,
    val channel: String,
    val instrumentType: String,
    val instrumentLastDigits: String?,
    val merchantName: String?,
    val reference: String?,
    val availableBalanceMinor: Long?,
    val descriptionRaw: String
)

data class StatementImportRequest(
    val sourceBankCode: String,
    val accountId: String,
    val statementFromEpochMs: Long?,
    val statementToEpochMs: Long?,
    val transactions: List<StatementImportTxn>,
    /** Card statements only; saved as a statement summary (and an EARNED points entry) with the import. */
    val rewards: StatementRewards? = null
)

data class StatementImportMiss(
    val descriptionRaw: String,
    val amountMinor: Long,
    val type: String,
    val occurredAtEpochMs: Long
)

data class StatementImportResult(
    val inserted: Int,
    val matched: Int,
    val skippedDuplicate: Int,
    val duplicateIds: List<String>,
    val matchedIds: List<String>,
    val missed: List<StatementImportMiss>
)
