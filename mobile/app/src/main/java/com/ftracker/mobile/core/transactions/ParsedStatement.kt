package com.ftracker.mobile.core.transactions

data class ParsedStatement(
    val sourceBankCode: String?,
    val lastDigits: String?,
    val totalDueMinor: Long,
    val minimumDueMinor: Long?,
    val dueDateEpochMs: Long,
    val statementDateEpochMs: Long?,
    val confidence: Double,
    val rawText: String
)
