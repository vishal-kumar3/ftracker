package com.ftracker.mobile.feature.transactions.data.export

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionExportRow
import com.ftracker.mobile.feature.transactions.data.local.UnmatchedAlertExportRow
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import com.ftracker.mobile.feature.transactions.data.export.AlertTextMasker
import java.io.Writer
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId

class CsvLedgerExporter {
    fun writeLedger(
        writer: Writer,
        transactions: List<TransactionExportRow>,
        unmatchedAlerts: List<UnmatchedAlertExportRow>,
        accountsById: Map<String, AccountEntity> = emptyMap(),
        maskRawText: Boolean = true
    ): Int {
        writeRow(writer, HEADER)
        transactions.forEach { transaction ->
            writeRow(writer, transaction.toCsvRow(accountsById, maskRawText))
        }
        unmatchedAlerts.forEach { alert ->
            writeRow(writer, alert.toCsvRow(maskRawText))
        }
        writer.flush()
        return transactions.size + unmatchedAlerts.size
    }

    /** `card_statements.csv`: one row per non-deleted statement; dates are IST calendar days. */
    fun writeCardStatements(
        writer: Writer,
        statements: List<CardStatementEntity>,
        accountsById: Map<String, AccountEntity> = emptyMap(),
        maskIdentifiers: Boolean = true
    ): Int {
        writeRow(writer, STATEMENT_HEADER)
        statements.forEach { statement ->
            val accountName: String = accountsById[statement.accountId]?.displayName.orEmpty()
            val exportedAccountName: String =
                if (maskIdentifiers) accountName.replace(Regex("""([•*Xx]{2,}|[0-9]{3,4})$""")) { match ->
                    match.value.takeLast(4).let { "••••$it" }
                } else accountName
            writeRow(
                writer,
                listOf(
                    statement.id,
                    statement.accountId,
                    exportedAccountName,
                    statement.statementDateEpochMs?.let { value -> istDate(value) }.orEmpty(),
                    istDate(statement.dueDateEpochMs),
                    formatAmount(statement.totalDueMinor),
                    statement.totalDueMinor.toString(),
                    statement.minimumDueMinor?.let { value -> formatAmount(value) }.orEmpty(),
                    statement.minimumDueMinor?.toString().orEmpty(),
                    formatAmount(statement.paidMinor),
                    statement.paidMinor.toString(),
                    statement.status,
                    statement.sourceAlertId.orEmpty(),
                    statement.createdAtEpochMs.toString(),
                    Instant.ofEpochMilli(statement.createdAtEpochMs).toString(),
                    statement.updatedAtEpochMs.toString(),
                    Instant.ofEpochMilli(statement.updatedAtEpochMs).toString()
                )
            )
        }
        writer.flush()
        return statements.size
    }

    private fun TransactionExportRow.toCsvRow(
        accountsById: Map<String, AccountEntity>,
        maskRawText: Boolean
    ): List<String> {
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
            instrumentLastDigits?.let { digits ->
                if (maskRawText) AlertTextMasker.maskIdentifier(digits) else digits
            }.orEmpty(),
            merchantName.orEmpty(),
            reference.orEmpty(),
            availableBalanceMinor?.let { value -> formatAmount(value) }.orEmpty(),
            availableBalanceMinor?.toString().orEmpty(),
            sourceBankCode.orEmpty(),
            confidence.toString(),
            if (isReviewed) VALUE_TRUE else VALUE_FALSE,
            possibleDuplicateOfId.orEmpty(),
            createdAtEpochMs.toString(),
            Instant.ofEpochMilli(createdAtEpochMs).toString(),
            updatedAtEpochMs.toString(),
            Instant.ofEpochMilli(updatedAtEpochMs).toString(),
            parserVersion?.toString().orEmpty(),
            rawAlertText.orEmpty().let { text -> if (maskRawText) AlertTextMasker.mask(text) else text },
            accountId.orEmpty(),
            accountName,
            transferCounterpartyAccountId.orEmpty(),
            categoryId.orEmpty(),
            note.orEmpty(),
            formatTags(tagsJson),
            if (isTimeUnknown) VALUE_TRUE else VALUE_FALSE
        )
    }

    private fun UnmatchedAlertExportRow.toCsvRow(maskRawText: Boolean): List<String> {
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
            if (maskRawText) AlertTextMasker.mask(normalizedText) else normalizedText,
            "",
            "",
            "",
            "",
            "",
            "",
            ""
        )
    }

    private fun formatTags(tagsJson: String?): String =
        TransactionTags.decode(tagsJson).joinToString(separator = ";")

    private fun istDate(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).atZone(IST).toLocalDate().toString()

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
            "transfer_counterparty_account_id",
            "category_id",
            "note",
            "tags",
            "is_time_unknown"
        )
        private val IST: ZoneId = ZoneId.of("Asia/Kolkata")
        private val STATEMENT_HEADER: List<String> = listOf(
            "id",
            "account_id",
            "account_name",
            "statement_date_ist",
            "due_date_ist",
            "total_due",
            "total_due_minor",
            "minimum_due",
            "minimum_due_minor",
            "paid",
            "paid_minor",
            "status",
            "source_alert_id",
            "created_at_epoch_ms",
            "created_at_utc",
            "updated_at_epoch_ms",
            "updated_at_utc"
        )
    }
}
