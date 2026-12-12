package com.ftracker.mobile.feature.transactions.domain

/** Ledger CSV choices from the export dialog. Defaults are the safe ones. */
enum class ExportPrivacy {
    MASKED,
    FULL
}

data class CsvExportOptions(
    val includeUnmatchedAlerts: Boolean = false,
    val includePending: Boolean = false,
    val privacy: ExportPrivacy = ExportPrivacy.MASKED,
    /** Backward-compatible JVM constructor until all callers move to [privacy]. */
    val showFullAlertText: Boolean = false
)
