package com.ftracker.mobile.feature.transactions.domain

data class CsvImportResult(
    val insertedTransactions: Int,
    val skippedTransactions: Int,
    val insertedUnmatchedAlerts: Int,
    val skippedUnmatchedAlerts: Int
) {
    val insertedCount: Int
        get() = insertedTransactions + insertedUnmatchedAlerts
    val skippedCount: Int
        get() = skippedTransactions + skippedUnmatchedAlerts
}
