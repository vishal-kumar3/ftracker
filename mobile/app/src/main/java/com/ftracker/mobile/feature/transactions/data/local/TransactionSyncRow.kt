package com.ftracker.mobile.feature.transactions.data.local

data class TransactionSyncRow(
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
    val possibleDuplicateOfId: String?,
    val descriptionRaw: String?,
    val note: String?,
    val tagsJson: String?,
    val counterpartyId: String? = null
)
