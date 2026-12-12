package com.ftracker.mobile.core.transactions

data class ParsedTransaction(
    val sourceId: String,
    val sourceBankCode: String?,
    val type: TransactionType,
    val amountMinor: Long,
    val currencyCode: String,
    val channel: TransactionChannel,
    val instrument: PaymentInstrument,
    val merchantName: String?,
    val reference: String?,
    val availableBalanceMinor: Long?,
    val confidence: Double,
    val confidenceReasons: Set<ParseConfidenceReason> = emptySet(),
    val confidenceBand: ParseConfidenceBand = when {
        confidence >= 0.85 -> ParseConfidenceBand.HIGH
        confidence >= 0.65 -> ParseConfidenceBand.MEDIUM
        else -> ParseConfidenceBand.LOW
    },
    val rawText: String,
    val occurredAtEpochMs: Long? = null,
    val isTimeUnknown: Boolean = false,
    val merchantRaw: String? = null,
    val counterpartyAccountMask: String? = null
)

data class PaymentInstrument(
    val type: PaymentInstrumentType,
    val lastDigits: String?
)

enum class TransactionType {
    DEBIT,
    CREDIT,
    TRANSFER
}

enum class TransactionChannel {
    UPI,
    IMPS,
    NEFT,
    RTGS,
    ATM,
    POS,
    CARD,
    ONLINE,
    WALLET,
    UNKNOWN
}

enum class PaymentInstrumentType {
    ACCOUNT,
    CREDIT_CARD,
    DEBIT_CARD,
    CARD,
    WALLET,
    UNKNOWN
}
