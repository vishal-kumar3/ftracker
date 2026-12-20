package com.ftracker.mobile.feature.transactions.data.export

import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import java.io.Reader

class CsvLedgerParseException(message: String) : IllegalArgumentException(message)

data class CsvLedgerFile(
    val transactions: List<CsvTransactionRow>,
    val unmatchedAlerts: List<CsvUnmatchedAlertRow>
)

data class CsvTransactionRow(
    val id: String,
    val sourceAlertId: String,
    val notificationKey: String,
    val sourcePackage: String,
    val occurredAtEpochMs: Long,
    val type: String,
    val amountMinor: Long,
    val currencyCode: String,
    val channel: String,
    val instrumentType: String,
    val instrumentLastDigits: String?,
    val merchantName: String?,
    val reference: String?,
    val availableBalanceMinor: Long?,
    val sourceBankCode: String?,
    val confidence: Double,
    val isReviewed: Boolean,
    val possibleDuplicateOfId: String?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val parserVersion: Int?,
    val rawAlertText: String?,
    val accountId: String?,
    val accountName: String?,
    val transferCounterpartyAccountId: String?,
    val categoryId: String?,
    val note: String?,
    val tagsJson: String?,
    val isTimeUnknown: Boolean
)

data class CsvUnmatchedAlertRow(
    val id: String,
    val notificationKey: String,
    val sourcePackage: String,
    val title: String,
    val normalizedText: String,
    val postedAtEpochMs: Long,
    val firstSeenAtEpochMs: Long,
    val lastSeenAtEpochMs: Long,
    val parserVersion: Int
)

class CsvLedgerParser {
    fun parse(reader: Reader): CsvLedgerFile {
        val records: List<List<String>> = readRecords(reader)
        if (records.isEmpty()) {
            throw CsvLedgerParseException("CSV is empty")
        }
        val header: List<String> = records.first().map { cell -> cell.trim().removePrefix("\uFEFF") }
        if (header != CsvLedgerFormat.HEADER) {
            throw CsvLedgerParseException("CSV header is not a Ftracker ledger export")
        }
        val transactions: MutableList<CsvTransactionRow> = mutableListOf()
        val unmatchedAlerts: MutableList<CsvUnmatchedAlertRow> = mutableListOf()
        records.drop(1).forEachIndexed { index, cells ->
            if (cells.size == 1 && cells[0].isBlank()) {
                return@forEachIndexed
            }
            if (cells.size != CsvLedgerFormat.HEADER.size) {
                throw CsvLedgerParseException("Row ${index + 2} has ${cells.size} columns")
            }
            val row: Map<String, String> = CsvLedgerFormat.HEADER.zip(cells.map(CsvLedgerFormat::stripFormulaPrefix)).toMap()
            when (row.getValue("record_kind")) {
                CsvLedgerFormat.RECORD_KIND_TRANSACTION -> transactions.add(parseTransaction(row, index + 2))
                CsvLedgerFormat.RECORD_KIND_UNMATCHED_ALERT -> unmatchedAlerts.add(parseUnmatched(row, index + 2))
                else -> throw CsvLedgerParseException("Row ${index + 2} has unknown record_kind")
            }
        }
        return CsvLedgerFile(transactions = transactions, unmatchedAlerts = unmatchedAlerts)
    }

    private fun parseTransaction(row: Map<String, String>, line: Int): CsvTransactionRow {
        val id: String = required(row, "id", line)
        val sourceAlertId: String = required(row, "source_alert_id", line)
        val type: String = required(row, "type", line)
        if (TransactionType.entries.none { value -> value.name == type }) {
            throw CsvLedgerParseException("Row $line has invalid type")
        }
        val amountMinor: Long = requiredLong(row, "amount_minor", line)
        if (amountMinor <= 0L) {
            throw CsvLedgerParseException("Row $line amount_minor must be > 0")
        }
        val currencyCode: String = required(row, "currency_code", line)
        if (currencyCode != "INR") {
            throw CsvLedgerParseException("Row $line currency_code must be INR")
        }
        return CsvTransactionRow(
            id = id,
            sourceAlertId = sourceAlertId,
            notificationKey = row.getValue("notification_key"),
            sourcePackage = row.getValue("source_package"),
            occurredAtEpochMs = requiredLong(row, "occurred_at_epoch_ms", line),
            type = type,
            amountMinor = amountMinor,
            currencyCode = currencyCode,
            channel = row.getValue("channel").ifBlank { "UNKNOWN" },
            instrumentType = row.getValue("instrument_type").ifBlank { "UNKNOWN" },
            instrumentLastDigits = optional(row, "instrument_last_digits"),
            merchantName = optional(row, "merchant_or_title"),
            reference = optional(row, "reference"),
            availableBalanceMinor = optionalLong(row, "available_balance_minor", line),
            sourceBankCode = optional(row, "source_bank_code"),
            confidence = requiredDouble(row, "confidence", line),
            isReviewed = requiredBoolean(row, "is_reviewed", line),
            possibleDuplicateOfId = optional(row, "possible_duplicate_of_id"),
            createdAtEpochMs = requiredLong(row, "created_at_epoch_ms", line),
            updatedAtEpochMs = requiredLong(row, "updated_at_epoch_ms", line),
            parserVersion = optionalInt(row, "parser_version", line),
            rawAlertText = optional(row, "raw_alert_text"),
            accountId = optional(row, "account_id"),
            accountName = optional(row, "account_name"),
            transferCounterpartyAccountId = optional(row, "transfer_counterparty_account_id"),
            categoryId = optional(row, "category_id"),
            note = optional(row, "note"),
            tagsJson = TransactionTags.encode(row.getValue("tags").split(';')),
            isTimeUnknown = optionalBoolean(row, "is_time_unknown")
        )
    }

    private fun parseUnmatched(row: Map<String, String>, line: Int): CsvUnmatchedAlertRow {
        val id: String = required(row, "id", line)
        val title: String = row.getValue("merchant_or_title")
        val text: String = optional(row, "raw_alert_text") ?: title
        return CsvUnmatchedAlertRow(
            id = id,
            notificationKey = row.getValue("notification_key"),
            sourcePackage = row.getValue("source_package"),
            title = title,
            normalizedText = text,
            postedAtEpochMs = requiredLong(row, "occurred_at_epoch_ms", line),
            firstSeenAtEpochMs = requiredLong(row, "created_at_epoch_ms", line),
            lastSeenAtEpochMs = requiredLong(row, "updated_at_epoch_ms", line),
            parserVersion = optionalInt(row, "parser_version", line) ?: 0
        )
    }

    private fun required(row: Map<String, String>, key: String, line: Int): String {
        val value: String = row.getValue(key).trim()
        if (value.isEmpty()) {
            throw CsvLedgerParseException("Row $line is missing $key")
        }
        return value
    }

    private fun optional(row: Map<String, String>, key: String): String? =
        row.getValue(key).trim().ifBlank { null }

    private fun requiredLong(row: Map<String, String>, key: String, line: Int): Long {
        return required(row, key, line).toLongOrNull()
            ?: throw CsvLedgerParseException("Row $line has invalid $key")
    }

    private fun optionalLong(row: Map<String, String>, key: String, line: Int): Long? {
        val value: String = row.getValue(key).trim()
        if (value.isEmpty()) {
            return null
        }
        return value.toLongOrNull() ?: throw CsvLedgerParseException("Row $line has invalid $key")
    }

    private fun optionalInt(row: Map<String, String>, key: String, line: Int): Int? {
        val value: String = row.getValue(key).trim()
        if (value.isEmpty()) {
            return null
        }
        return value.toIntOrNull() ?: throw CsvLedgerParseException("Row $line has invalid $key")
    }

    private fun requiredDouble(row: Map<String, String>, key: String, line: Int): Double {
        return required(row, key, line).toDoubleOrNull()
            ?: throw CsvLedgerParseException("Row $line has invalid $key")
    }

    private fun requiredBoolean(row: Map<String, String>, key: String, line: Int): Boolean {
        return when (required(row, key, line)) {
            CsvLedgerFormat.VALUE_TRUE -> true
            CsvLedgerFormat.VALUE_FALSE -> false
            else -> throw CsvLedgerParseException("Row $line has invalid $key")
        }
    }

    private fun optionalBoolean(row: Map<String, String>, key: String): Boolean =
        row.getValue(key).trim() == CsvLedgerFormat.VALUE_TRUE

    private fun readRecords(reader: Reader): List<List<String>> {
        val text: String = reader.readText().removePrefix("\uFEFF")
        val records: MutableList<List<String>> = mutableListOf()
        val cells: MutableList<String> = mutableListOf()
        val cell: StringBuilder = StringBuilder()
        var inQuotes: Boolean = false
        var index: Int = 0
        while (index < text.length) {
            val character: Char = text[index]
            when {
                inQuotes && character == '"' && index + 1 < text.length && text[index + 1] == '"' -> {
                    cell.append('"')
                    index += 1
                }
                character == '"' -> inQuotes = !inQuotes
                !inQuotes && character == ',' -> {
                    cells.add(cell.toString())
                    cell.clear()
                }
                !inQuotes && (character == '\n' || character == '\r') -> {
                    cells.add(cell.toString())
                    cell.clear()
                    records.add(cells.toList())
                    cells.clear()
                    if (character == '\r' && index + 1 < text.length && text[index + 1] == '\n') {
                        index += 1
                    }
                }
                else -> cell.append(character)
            }
            index += 1
        }
        if (inQuotes) {
            throw CsvLedgerParseException("CSV has an unclosed quote")
        }
        if (cell.isNotEmpty() || cells.isNotEmpty()) {
            cells.add(cell.toString())
            records.add(cells.toList())
        }
        return records
    }
}
