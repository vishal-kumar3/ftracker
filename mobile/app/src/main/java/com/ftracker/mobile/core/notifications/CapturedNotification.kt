package com.ftracker.mobile.core.notifications

import com.ftracker.mobile.core.transactions.ParsedTransaction

data class CapturedNotification(
    val key: String,
    val packageName: String,
    val title: String,
    val text: String,
    val postedAtEpochMs: Long,
    val parsedTransaction: ParsedTransaction? = null
)
