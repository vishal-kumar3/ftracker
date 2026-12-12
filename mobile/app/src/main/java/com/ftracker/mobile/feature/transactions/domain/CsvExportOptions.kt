package com.ftracker.mobile.feature.transactions.domain

/** Ledger CSV choices from the export dialog. Defaults are the safe ones. */
data class CsvExportOptions(
    val includeUnmatchedAlerts: Boolean = false,
    val includePending: Boolean = false,
    /** When false (default), `raw_alert_text` digits and UPI handles are masked. */
    val showFullAlertText: Boolean = false
)
