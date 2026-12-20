package com.ftracker.mobile.feature.transactions.data.export

/** Shared ledger CSV header and formula-prefix rules for export and import. */
internal object CsvLedgerFormat {
    const val RECORD_KIND_TRANSACTION: String = "transaction"
    const val RECORD_KIND_UNMATCHED_ALERT: String = "unmatched_alert"
    const val VALUE_TRUE: String = "true"
    const val VALUE_FALSE: String = "false"
    val HEADER: List<String> = listOf(
        "record_kind",
        "id",
        "source_alert_id",
        "notification_key",
        "source_package",
        "occurred_at_epoch_ms",
        "occurred_at_utc",
        "type",
        "amount",
        "amount_minor",
        "currency_code",
        "channel",
        "instrument_type",
        "instrument_last_digits",
        "merchant_or_title",
        "reference",
        "available_balance",
        "available_balance_minor",
        "source_bank_code",
        "confidence",
        "is_reviewed",
        "possible_duplicate_of_id",
        "created_at_epoch_ms",
        "created_at_utc",
        "updated_at_epoch_ms",
        "updated_at_utc",
        "parser_version",
        "raw_alert_text",
        "account_id",
        "account_name",
        "transfer_counterparty_account_id",
        "category_id",
        "note",
        "tags",
        "is_time_unknown"
    )
    val DANGEROUS_PREFIXES: Set<Char> = setOf(
        '=',
        '+',
        '-',
        '@',
        '\t',
        '\uFEFF',
        '\uFF1D',
        '\uFF0B',
        '\uFF0D',
        '\uFF20'
    )

    fun startsLikeFormula(value: String): Boolean {
        val firstNonWhitespace: Char = value.firstOrNull { character -> !character.isWhitespace() }
            ?: return false
        return firstNonWhitespace in DANGEROUS_PREFIXES
    }

    /** Undo the leading `'` that export adds so spreadsheet apps do not treat the cell as a formula. */
    fun stripFormulaPrefix(value: String): String {
        if (value.startsWith("'") && startsLikeFormula(value.substring(1))) {
            return value.substring(1)
        }
        return value
    }
}
