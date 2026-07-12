package com.ftracker.mobile.core.transactions

data class BankTransactionPattern(
    val id: String,
    val bankCode: String?,
    val bodyPattern: Regex,
    val type: TransactionType,
    val channel: TransactionChannel = TransactionChannel.UNKNOWN,
    val instrumentType: PaymentInstrumentType = PaymentInstrumentType.UNKNOWN,
    val amountGroup: String = "amount",
    val merchantGroup: String? = null,
    val instrumentGroup: String? = null,
    val referenceGroup: String? = null,
    val balanceGroup: String? = null,
    val currencyCode: String = "INR",
    val confidenceBonus: Double = 0.0
)
