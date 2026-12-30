package com.ftracker.mobile.feature.transactions.domain

data class CaptureCounts(
    val readCount: Int = 0,
    val notUnderstoodCount: Int = 0,
    val lastAlertAtEpochMs: Long? = null
)
