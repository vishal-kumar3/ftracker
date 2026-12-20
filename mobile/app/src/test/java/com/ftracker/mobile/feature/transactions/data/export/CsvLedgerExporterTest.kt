package com.ftracker.mobile.feature.transactions.data.export

import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionExportRow
import com.ftracker.mobile.feature.transactions.data.local.UnmatchedAlertExportRow
import java.io.StringReader
import java.io.StringWriter
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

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

    @Test
    fun writeLedgerAddsReviewMetadataColumnsAndMasksRawTextByDefault(): Unit {
        val writer = StringWriter()
        exporter.writeLedger(
            writer = writer,
            transactions = listOf(
                createTransaction(merchantName = "TEST MERCHANT").copy(
                    isReviewed = false,
                    categoryId = "groceries",
                    note = "weekly",
                    tagsJson = "[\"refund\",\"one_off\"]",
                    isTimeUnknown = true,
                    parserVersion = 7,
                    rawAlertText = "Rs.450.00 debited from A/c XX1357 to test.merchant@okbank Ref 412839001"
                )
            ),
            unmatchedAlerts = emptyList()
        )
        val lines: List<String> = writer.toString().trim().lines()
        val header: List<String> = lines[0].split(",").map { cell -> cell.trim('"') }
        val row: List<String> = lines[1].split("\",\"").map { cell -> cell.trim('"') }
        fun cell(name: String): String = row[header.indexOf(name)]
        assertEquals("false", cell("is_reviewed"))
        assertEquals("groceries", cell("category_id"))
        assertEquals("weekly", cell("note"))
        assertEquals("refund;one_off", cell("tags"))
        assertEquals("true", cell("is_time_unknown"))
        assertEquals("7", cell("parser_version"))
        assertEquals("Rs.450.00 debited from A/c XXXXXX to ***@okbank Ref XXXXXXXXX", cell("raw_alert_text"))
    }

    @Test
    fun writeLedgerCanExportFullRawText(): Unit {
        val writer = StringWriter()
        exporter.writeLedger(
            writer = writer,
            transactions = listOf(createTransaction(merchantName = "M").copy(rawAlertText = "Card XX1357 used")),
            unmatchedAlerts = listOf(createUnmatchedAlert(normalizedText = "A/c 13579 credited")),
            maskRawText = false
        )
        assertContains(writer.toString(), "Card XX1357 used")
        assertContains(writer.toString(), "A/c 13579 credited")
    }

    @Test
    fun writeLedgerMasksUnmatchedAlertTextByDefault(): Unit {
        val writer = StringWriter()
        exporter.writeLedger(
            writer = writer,
            transactions = emptyList(),
            unmatchedAlerts = listOf(createUnmatchedAlert(normalizedText = "A/c 13579 credited"))
        )
        assertContains(writer.toString(), "A/c XXXXX credited")
        assertFalse(writer.toString().contains("13579"))
    }

    @Test
    fun writeCardStatementsUsesIstDatesAndAccountNames(): Unit {
        val writer = StringWriter()
        val dueIst: Long = java.time.LocalDate.of(2026, 12, 20)
            .atStartOfDay(java.time.ZoneId.of("Asia/Kolkata")).toInstant().toEpochMilli()
        val count: Int = exporter.writeCardStatements(
            writer = writer,
            statements = listOf(
                CardStatementEntity(
                    id = "stmt-1",
                    accountId = "acct-1",
                    sourceAlertId = null,
                    totalDueMinor = 1234500L,
                    minimumDueMinor = 61700L,
                    dueDateEpochMs = dueIst,
                    statementDateEpochMs = null,
                    paidMinor = 0L,
                    status = "OPEN",
                    createdAtEpochMs = 1_700_000_000_000L,
                    updatedAtEpochMs = 1_700_000_000_000L,
                    deletedAtEpochMs = null
                )
            )
        )
        val csv: String = writer.toString()
        assertEquals(1, count)
        assertContains(csv.lines()[0], "\"due_date_ist\"")
        assertContains(csv, "\"stmt-1\",\"acct-1\",\"\",\"\",\"2026-12-20\",\"12345.00\",\"1234500\",\"617.00\",\"61700\",\"0.00\",\"0\",\"OPEN\"")
    }

    @Test
    fun writeLedgerRoundTripsThroughParser(): Unit {
        val writer = StringWriter()
        exporter.writeLedger(
            writer = writer,
            transactions = listOf(createTransaction(merchantName = "SAMPLE SHOP")),
            unmatchedAlerts = listOf(createUnmatchedAlert(normalizedText = "Rs.250.00 for SAMPLE SHOP")),
            maskRawText = false
        )
        val file: CsvLedgerFile = CsvLedgerParser().parse(StringReader(writer.toString()))
        assertEquals(1, file.transactions.size)
        assertEquals("SAMPLE SHOP", file.transactions[0].merchantName)
        assertEquals(12345L, file.transactions[0].amountMinor)
        assertEquals(1, file.unmatchedAlerts.size)
        assertEquals("alert-2", file.unmatchedAlerts[0].id)
    }

    @Test
    fun maskerKeepsAmountsAndShortNumbers(): Unit {
        assertEquals(
            "INR 12345.00 spent on card XXXXXX on 09-12-26 at 10:05, call XXXXXXXXXX",
            AlertTextMasker.mask("INR 12345.00 spent on card XX1357 on 09-12-26 at 10:05, call 1800123456")
        )
        assertEquals("₹1,23,456 to ***@upi", AlertTextMasker.mask("₹1,23,456 to sample.shop@upi"))
        assertEquals("***@example.test", AlertTextMasker.mask("sample.user+tag@example.test"))
    }

    @Test
    fun structuredIdentifierMaskingCoversVpaPhoneAndAccountMask(): Unit {
        assertEquals("***@okaxis", AlertTextMasker.maskIdentifier("asha.test@okaxis"))
        assertEquals("******1357", AlertTextMasker.maskIdentifier("9000001357"))
        assertEquals("XX2468", AlertTextMasker.maskIdentifier("2468"))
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
