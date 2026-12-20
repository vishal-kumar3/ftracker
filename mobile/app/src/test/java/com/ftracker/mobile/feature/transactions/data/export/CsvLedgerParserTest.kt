package com.ftracker.mobile.feature.transactions.data.export

import com.ftracker.mobile.feature.transactions.data.local.TransactionExportRow
import com.ftracker.mobile.feature.transactions.data.local.UnmatchedAlertExportRow
import java.io.StringReader
import java.io.StringWriter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CsvLedgerParserTest {
    private val exporter: CsvLedgerExporter = CsvLedgerExporter()
    private val parser: CsvLedgerParser = CsvLedgerParser()

    @Test
    fun parseReadsQuotedCommasAndStripsFormulaPrefix(): Unit {
        val writer = StringWriter()
        exporter.writeLedger(
            writer = writer,
            transactions = listOf(createTransaction(merchantName = "=SAMPLE SHOP, \"A\"")),
            unmatchedAlerts = emptyList(),
            maskRawText = false
        )
        val file: CsvLedgerFile = parser.parse(StringReader(writer.toString()))
        assertEquals(1, file.transactions.size)
        assertEquals("=SAMPLE SHOP, \"A\"", file.transactions[0].merchantName)
        assertEquals(12345L, file.transactions[0].amountMinor)
        assertEquals("transaction-1", file.transactions[0].id)
    }

    @Test
    fun parseRoundTripsUnmatchedAlertRows(): Unit {
        val writer = StringWriter()
        exporter.writeLedger(
            writer = writer,
            transactions = emptyList(),
            unmatchedAlerts = listOf(createUnmatchedAlert()),
            maskRawText = false
        )
        val file: CsvLedgerFile = parser.parse(StringReader(writer.toString()))
        assertEquals(0, file.transactions.size)
        assertEquals(1, file.unmatchedAlerts.size)
        assertEquals("alert-2", file.unmatchedAlerts[0].id)
        assertEquals("BANK", file.unmatchedAlerts[0].title)
        assertTrue(file.unmatchedAlerts[0].normalizedText.contains("SAMPLE SHOP"))
    }

    @Test
    fun parseRejectsUnknownHeaderWithoutReadingRows(): Unit {
        val csv: String = "\"date\",\"amount\"\n\"2026-12-20\",\"123.45\"\n"
        val error: CsvLedgerParseException = assertFailsWith {
            parser.parse(StringReader(csv))
        }
        assertEquals("CSV header is not a Ftracker ledger export", error.message)
    }

    @Test
    fun parseRejectsNonPositiveAmountMinor(): Unit {
        val writer = StringWriter()
        exporter.writeLedger(
            writer = writer,
            transactions = listOf(createTransaction(merchantName = "SAMPLE SHOP").copy(amountMinor = 0L)),
            unmatchedAlerts = emptyList(),
            maskRawText = false
        )
        assertFailsWith<CsvLedgerParseException> {
            parser.parse(StringReader(writer.toString()))
        }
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
            accountId = "acct-1",
            transferCounterpartyAccountId = null,
            categoryId = "groceries",
            note = "weekly",
            tagsJson = "[\"one_off\"]",
            rawAlertText = "Rs.123.45 debited from A/c XX1234 for SAMPLE SHOP"
        )
    }

    private fun createUnmatchedAlert(): UnmatchedAlertExportRow {
        return UnmatchedAlertExportRow(
            id = "alert-2",
            notificationKey = "notification-2",
            sourcePackage = "com.bank",
            title = "BANK",
            normalizedText = "Rs.250.00 debited for SAMPLE SHOP",
            postedAtEpochMs = 1_700_000_003_000L,
            firstSeenAtEpochMs = 1_700_000_004_000L,
            lastSeenAtEpochMs = 1_700_000_005_000L,
            parserVersion = 1
        )
    }
}
