package com.ftracker.mobile.feature.transactions.domain

data class UnmatchedTeachAlert(
    val alertId: String,
    val sender: String,
    val normalizedText: String
)
