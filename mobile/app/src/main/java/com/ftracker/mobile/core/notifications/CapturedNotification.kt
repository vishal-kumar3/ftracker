package com.ftracker.mobile.core.notifications

data class CapturedNotification(
    val key: String,
    val packageName: String,
    val title: String,
    val text: String,
    val postedAtEpochMs: Long
)
