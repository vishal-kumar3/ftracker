package com.ftracker.mobile.feature.transactions.data.export

import com.ftracker.mobile.feature.transactions.data.local.TransactionExportRow
import com.ftracker.mobile.feature.transactions.data.local.UnmatchedAlertExportRow
import java.io.StringWriter
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class CsvLedgerExporterTest {
    private val exporter: CsvLedgerExporter = CsvLedgerExporter()

    @Test
    fun writeLedgerQuotesAndEscapesCells(): Unit {
        val writer = StringWriter()
        val rowCount: Int = exporter.writeLedger(
            writer = writer,
            transactions = listOf(createTransaction(merchantName = "Cafe, \"South\"")),
            unmatchedAlerts = emptyList()
        )
        assertEquals(1, rowCount)
        assertContains(writer.toString(), "\"Cafe, \"\"South\"\"\"")
    }

    @Test
    fun writeLedgerNeutralizesFormulaLikeText(): Unit {
        val writer = StringWriter()
        exporter.writeLedger(
            writer = writer,
            transactions = listOf(createTransaction(merchantName = "=IMPORTXML(\"https://example.test\")")),
            unmatchedAlerts = listOf(createUnmatchedAlert(normalizedText = "+cmd|' /C calc'!A0"))
        )
        val csv: String = writer.toString()
        assertContains(csv, "\"'=IMPORTXML(\"\"https://example.test\"\")\"")
        assertContains(csv, "\"'+cmd|' /C calc'!A0\"")
    }

    @Test
    fun writeLedgerKeepsOneRecordPerLine(): Unit {
        val writer = StringWriter()
        exporter.writeLedger(
            writer = writer,
            transactions = emptyList(),
            unmatchedAlerts = listOf(createUnmatchedAlert(normalizedText = "Line one\nLine two\rLine three"))
        )
        assertContains(writer.toString(), "Line one Line two Line three")
    }

    private fun createTransaction(merchantName: String): TransactionExportRow {
        return TransactionExportRow(
            id = "transaction-1",
            sourceAlertId = "alert-1",
            notificationKey = "notification-1",
            sourcePackage = "com.bank",
            sourceBankCode = "HDFC",
            type = "DEBIT",
            amountMinor = 12345L,
            currencyCode = "INR",
            channel = "UPI",
            instrumentType = "ACCOUNT",
            instrumentLastDigits = "1234",
            merchantName = merchantName,
            reference = "REF123",
            availableBalanceMinor = 90000L,
            confidence = 0.95,
            occurredAtEpochMs = 1_700_000_000_000L,
            createdAtEpochMs = 1_700_000_001_000L,
            updatedAtEpochMs = 1_700_000_002_000L,
            possibleDuplicateOfId = null,
            accountId = null,
            transferCounterpartyAccountId = null
        )
    }

    private fun createUnmatchedAlert(normalizedText: String): UnmatchedAlertExportRow {
        return UnmatchedAlertExportRow(
            id = "alert-2",
            notificationKey = "notification-2",
            sourcePackage = "com.bank",
            title = "BANK",
            normalizedText = normalizedText,
            postedAtEpochMs = 1_700_000_003_000L,
            firstSeenAtEpochMs = 1_700_000_004_000L,
            lastSeenAtEpochMs = 1_700_000_005_000L,
            parserVersion = 1
        )
    }
}
