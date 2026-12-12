package com.ftracker.mobile.feature.transactions.data.local

data class InboxTwinState(
    val transactionId: String,
    val twinReviewed: Boolean,
    val twinMerchantName: String? = null,
    val twinAmountMinor: Long? = null,
    val twinOccurredAtEpochMs: Long? = null
)
