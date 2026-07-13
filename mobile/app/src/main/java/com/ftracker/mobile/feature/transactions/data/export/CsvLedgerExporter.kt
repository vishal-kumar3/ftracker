package com.ftracker.mobile.feature.transactions.data.export

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionExportRow
import com.ftracker.mobile.feature.transactions.data.local.UnmatchedAlertExportRow
import java.io.Writer
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

class CsvLedgerExporter {
    fun writeLedger(
        writer: Writer,
        transactions: List<TransactionExportRow>,
        unmatchedAlerts: List<UnmatchedAlertExportRow>,
        accountsById: Map<String, AccountEntity> = emptyMap()
    ): Int {
        writeRow(writer, HEADER)
        transactions.forEach { transaction ->
            writeRow(writer, transaction.toCsvRow(accountsById))
        }
        unmatchedAlerts.forEach { alert ->
            writeRow(writer, alert.toCsvRow())
        }
        writer.flush()
        return transactions.size + unmatchedAlerts.size
    }

    private fun TransactionExportRow.toCsvRow(accountsById: Map<String, AccountEntity>): List<String> {
        val accountName: String = accountId
            ?.let { id -> accountsById[id]?.displayName }
            .orEmpty()
        return listOf(
            RECORD_KIND_TRANSACTION,
            id,
            sourceAlertId,
            notificationKey,
            sourcePackage,
            occurredAtEpochMs.toString(),
            Instant.ofEpochMilli(occurredAtEpochMs).toString(),
            type,
            formatAmount(amountMinor),
            amountMinor.toString(),
            currencyCode,
            channel,
            instrumentType,
            instrumentLastDigits.orEmpty(),
            merchantName.orEmpty(),
            reference.orEmpty(),
            availableBalanceMinor?.let { value -> formatAmount(value) }.orEmpty(),
            availableBalanceMinor?.toString().orEmpty(),
            sourceBankCode.orEmpty(),
            confidence.toString(),
            VALUE_TRUE,
            possibleDuplicateOfId.orEmpty(),
            createdAtEpochMs.toString(),
            Instant.ofEpochMilli(createdAtEpochMs).toString(),
            updatedAtEpochMs.toString(),
            Instant.ofEpochMilli(updatedAtEpochMs).toString(),
            "",
            "",
            accountId.orEmpty(),
            accountName,
            transferCounterpartyAccountId.orEmpty()
        )
    }

    private fun UnmatchedAlertExportRow.toCsvRow(): List<String> {
        return listOf(
            RECORD_KIND_UNMATCHED_ALERT,
            id,
            id,
            notificationKey,
            sourcePackage,
            postedAtEpochMs.toString(),
            Instant.ofEpochMilli(postedAtEpochMs).toString(),
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            title,
            "",
            "",
            "",
            "",
            "",
            VALUE_FALSE,
            "",
            firstSeenAtEpochMs.toString(),
            Instant.ofEpochMilli(firstSeenAtEpochMs).toString(),
            lastSeenAtEpochMs.toString(),
            Instant.ofEpochMilli(lastSeenAtEpochMs).toString(),
            parserVersion.toString(),
            normalizedText,
            "",
            "",
            ""
        )
    }

    private fun writeRow(writer: Writer, cells: List<String>): Unit {
        writer.append(cells.joinToString(separator = ",") { value -> encodeCell(value) })
        writer.append('\n')
    }

    private fun encodeCell(value: String): String {
        val normalizedValue: String = value
            .replace('\u0000', ' ')
            .replace('\r', ' ')
            .replace('\n', ' ')
        val safeValue: String = if (startsLikeFormula(normalizedValue)) {
            "'$normalizedValue"
        } else {
            normalizedValue
        }
        return "\"${safeValue.replace("\"", "\"\"")}\""
    }

    private fun startsLikeFormula(value: String): Boolean {
        val firstNonWhitespace: Char = value.firstOrNull { character -> !character.isWhitespace() }
            ?: return false
        return firstNonWhitespace in DANGEROUS_PREFIXES
    }

    private fun formatAmount(amountMinor: Long): String {
        return BigDecimal(amountMinor)
            .divide(MINOR_UNIT_MULTIPLIER, 2, RoundingMode.UNNECESSARY)
            .toPlainString()
    }

    private companion object {
        private const val RECORD_KIND_TRANSACTION: String = "transaction"
        private const val RECORD_KIND_UNMATCHED_ALERT: String = "unmatched_alert"
        private const val VALUE_TRUE: String = "true"
        private const val VALUE_FALSE: String = "false"
        private val MINOR_UNIT_MULTIPLIER: BigDecimal = BigDecimal("100")
        private val DANGEROUS_PREFIXES: Set<Char> = setOf(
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
        private val HEADER: List<String> = listOf(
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
            "transfer_counterparty_account_id"
        )
    }
}
