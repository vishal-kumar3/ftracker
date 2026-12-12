package com.ftracker.mobile.feature.transactions.data.local

data class TransactionExportRow(
    val id: String,
    val sourceAlertId: String,
    val notificationKey: String,
    val sourcePackage: String,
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
    val confidence: Double,
    val occurredAtEpochMs: Long,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val possibleDuplicateOfId: String?,
    val accountId: String?,
    val transferCounterpartyAccountId: String?,
    val isReviewed: Boolean = true,
    val categoryId: String? = null,
    val note: String? = null,
    val tagsJson: String? = null,
    val isTimeUnknown: Boolean = false,
    val parserVersion: Int? = null,
    val rawAlertText: String? = null
)

data class UnmatchedAlertExportRow(
    val id: String,
    val notificationKey: String,
    val sourcePackage: String,
    val title: String,
    val normalizedText: String,
    val postedAtEpochMs: Long,
    val firstSeenAtEpochMs: Long,
    val lastSeenAtEpochMs: Long,
    val parserVersion: Int
)

data class ReconcileCandidateRow(
    val id: String,
    val reference: String?,
    val type: String,
    val amountMinor: Long,
    val accountId: String?,
    val occurredAtEpochMs: Long,
    val sourcePackage: String
)
