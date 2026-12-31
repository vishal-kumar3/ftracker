package com.ftracker.mobile.feature.transactions.domain

import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType

data class TransactionCandidateUpdate(
    val transactionId: String,
    val amountMinor: Long,
    val merchantName: String?,
    val type: TransactionType,
    val channel: TransactionChannel,
    val instrumentLastDigits: String?,
    val accountId: String?,
    val transferCounterpartyAccountId: String? = null,
    val note: String? = null,
    val tags: List<String> = emptyList(),
    val categoryId: String? = null,
    val occurredAtEpochMs: Long? = null
)

data class ManualTransactionCreate(
    val amountMinor: Long,
    val merchantName: String?,
    val type: TransactionType,
    val channel: TransactionChannel,
    val instrumentLastDigits: String?,
    val accountId: String?,
    val categoryId: String?,
    val note: String?,
    val tags: List<String> = emptyList(),
    val occurredAtEpochMs: Long? = null,
    val transferCounterpartyAccountId: String? = null
)

/** The stored alert behind a ledger row. Shown to the user only; never log it. */
data class BankMessage(val sourcePackage: String, val title: String, val text: String)

data class TransactionInboxItem(
    val alertId: String,
    val transactionId: String?,
    val sourcePackage: String,
    val title: String,
    val text: String,
    val postedAtEpochMs: Long,
    val occurredAtEpochMs: Long = postedAtEpochMs,
    val sourceBankCode: String?,
    val type: TransactionType?,
    val amountMinor: Long?,
    val currencyCode: String?,
    val channel: TransactionChannel?,
    val instrumentType: String? = null,
    val instrumentLastDigits: String?,
    val merchantName: String?,
    val reference: String?,
    val confidence: Double?,
    val isReviewed: Boolean,
    val isPossibleDuplicate: Boolean,
    val hasParsedTransaction: Boolean,
    val categoryId: String? = null,
    val accountId: String? = null,
    val accountDisplayName: String? = null,
    val transferCounterpartyAccountId: String? = null,
    val isTimeUnknown: Boolean = false,
    val isDuplicateOfReviewed: Boolean = false,
    val tags: List<String> = emptyList(),
    val note: String? = null,
    val counterpartyId: String? = null,
    /** The flagged twin, for "Same as …" (only set on a possible duplicate). */
    val duplicateOfMerchant: String? = null,
    val duplicateOfAmountMinor: Long? = null,
    val duplicateOfOccurredAtEpochMs: Long? = null,
    val payeeVpa: String? = null,
    val parseReasons: String? = null,
    val payerVpa: String? = null,
    val utr: String? = null,
    val rrn: String? = null,
    val payeeAccountMask: String? = null,
    val payerAccountMask: String? = null,
    val referenceKind: String? = null
)
