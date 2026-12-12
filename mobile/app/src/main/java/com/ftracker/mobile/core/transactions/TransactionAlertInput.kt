package com.ftracker.mobile.core.transactions

data class TransactionAlertInput(
    val sourceId: String,
    val sourcePackage: String,
    val title: String,
    val text: String,
    val postedAtEpochMs: Long,
    val isBundleLine: Boolean = false,
    val subText: String? = null,
    val isGroupSummary: Boolean = false
)
