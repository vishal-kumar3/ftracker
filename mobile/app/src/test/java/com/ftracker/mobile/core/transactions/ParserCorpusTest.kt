package com.ftracker.mobile.core.transactions

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.io.File
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ParserCorpusTest {
    private val parser: RegexTransactionParser = RegexTransactionParser()

    @Test
    fun everyCorpusLineMatchesItsExpectation(): Unit {
        val corpus: List<CorpusLine> = loadCorpus()
        assertTrue(corpus.isNotEmpty(), "parser corpus is empty")
        val mismatches: List<String> = corpus.flatMap { line -> checkLine(line) }
        assertTrue(mismatches.isEmpty(), "parser corpus mismatches:\n" + mismatches.joinToString(separator = "\n"))
    }

    @Test
    fun everyBankPatternHasCorpusLine(): Unit {
        val coveredPatterns: Set<String> = loadCorpus()
            .filter { line -> line.kind == KIND_TX }
            .map { line -> line.pattern }
            .toSet()
        val uncoveredPatterns: List<String> = IndianBankTransactionPatterns.all
            .map { pattern -> pattern.id }
            .filterNot { id -> id in coveredPatterns }
        assertTrue(uncoveredPatterns.isEmpty(), "patterns without a corpus line: $uncoveredPatterns")
    }

    @Test
    fun corpusHasAtLeastTenNoiseLines(): Unit {
        val noiseCount: Int = loadCorpus().count { line -> line.kind == KIND_NOISE }
        assertTrue(noiseCount >= MIN_NOISE_LINES, "expected at least $MIN_NOISE_LINES noise lines, found $noiseCount")
    }

    @Test
    fun parsedMerchantNamesAreNotBoilerplate(): Unit {
        val suspicious: List<String> = loadCorpus()
            .filter { line -> line.kind == KIND_TX }
            .mapNotNull { line ->
                val merchant: String? = parser.parseResult(line.input).transaction?.merchantName
                if (merchant != null && suspiciousMerchant.containsMatchIn(merchant)) "${line.id}: $merchant" else null
            }
        assertTrue(suspicious.isEmpty(), "merchant names look like boilerplate: $suspicious")
    }

    @Test
    fun payeeAccuracyIsAtLeastNinetyFivePercent(): Unit {
        val withPayee: List<CorpusLine> = loadCorpus()
            .filter { line -> line.kind == KIND_TX && line.expect.containsKey(FIELD_PAYEE) }
        assertTrue(withPayee.isNotEmpty(), "no corpus line pins a payee")
        val matched: Int = withPayee.count { line -> payeeMatches(line) }
        val accuracy: Double = matched.toDouble() / withPayee.size
        assertTrue(
            accuracy >= MIN_PAYEE_ACCURACY,
            "payee accuracy ${"%.1f".format(accuracy * 100)}% over ${withPayee.size} lines is below 95%"
        )
    }

    private fun checkLine(line: CorpusLine): List<String> {
        val result: TransactionParseResult = parser.parseResult(line.input)
        val where: String = "${line.fileName}:${line.lineNumber} ${line.id}"
        return when (line.kind) {
            KIND_TX -> checkTransaction(line, result, where)
            KIND_STATEMENT -> checkStatement(line, result, where)
            KIND_INFO -> checkNotParsed(where, result) + checkFlag(where, "isFinancialCandidate", result.isFinancialCandidate, true)
            KIND_NOISE -> checkNotParsed(where, result) +
                checkFlag(where, "isFinancialCandidate", result.isFinancialCandidate, false) +
                compareField(where, line.expect, "reason", result.noiseReason?.name)
            KIND_KNOWN_GAP -> checkKnownGap(line, result, where)
            else -> listOf("$where: unknown kind ${line.kind}")
        }
    }

    private fun checkTransaction(line: CorpusLine, result: TransactionParseResult, where: String): List<String> {
        val transaction: ParsedTransaction = result.transaction
            ?: return listOf("$where: transaction null≠parsed (statement=${result.statement != null})")
        if (result.statement != null) {
            return listOf("$where: statement parsed≠null (also a transaction)")
        }
        val firstPattern: String? = IndianBankTransactionPatterns.all
            .firstOrNull { pattern -> pattern.bodyPattern.containsMatchIn(result.normalizedText) }
            ?.id
        val patternMismatch: List<String> = if (firstPattern == line.pattern) {
            emptyList()
        } else {
            listOf("$where: pattern ${line.pattern}≠${firstPattern ?: "null"}")
        }
        val fieldMismatches: List<String> = listOf(
            compareField(where, line.expect, "type", transaction.type.name),
            compareField(where, line.expect, "amountMinor", transaction.amountMinor.toString()),
            compareField(where, line.expect, "bank", transaction.sourceBankCode),
            compareField(where, line.expect, "digits", (transaction.instrument.lastDigits?.length ?: 0).toString()),
            compareField(where, line.expect, FIELD_PAYEE, transaction.merchantName, ignoreCase = true),
            compareField(where, line.expect, "refKind", refKindOf(transaction, result.normalizedText))
        ).flatten()
        return patternMismatch + fieldMismatches
    }

    private fun checkStatement(line: CorpusLine, result: TransactionParseResult, where: String): List<String> {
        val statement: ParsedStatement = result.statement
            ?: return listOf("$where: statement null≠parsed")
        if (result.transaction != null) {
            return listOf("$where: transaction parsed≠null (also a statement)")
        }
        return listOf(
            compareField(where, line.expect, "totalDueMinor", statement.totalDueMinor.toString()),
            compareField(where, line.expect, "bank", statement.sourceBankCode),
            compareField(where, line.expect, "digits", (statement.lastDigits?.length ?: 0).toString())
        ).flatten()
    }

    private fun checkKnownGap(line: CorpusLine, result: TransactionParseResult, where: String): List<String> {
        val gapMismatch: List<String> = if (line.gap.isNullOrBlank()) listOf("$where: gap missing") else emptyList()
        return gapMismatch + checkNotParsed(where, result)
    }

    private fun checkNotParsed(where: String, result: TransactionParseResult): List<String> {
        val transactionMismatch: List<String> = if (result.transaction == null) {
            emptyList()
        } else {
            listOf("$where: transaction parsed≠null (${result.transaction.type} ${result.transaction.amountMinor})")
        }
        val statementMismatch: List<String> = if (result.statement == null) {
            emptyList()
        } else {
            listOf("$where: statement parsed≠null")
        }
        return transactionMismatch + statementMismatch
    }

    private fun checkFlag(where: String, field: String, actual: Boolean, expected: Boolean): List<String> {
        return if (actual == expected) emptyList() else listOf("$where: $field $expected≠$actual")
    }

    private fun payeeMatches(line: CorpusLine): Boolean {
        val transaction: ParsedTransaction? = parser.parseResult(line.input).transaction
        return compareField("", line.expect, FIELD_PAYEE, transaction?.merchantName, ignoreCase = true).isEmpty()
    }

    private fun compareField(
        where: String,
        expect: JsonObject,
        field: String,
        actual: String?,
        ignoreCase: Boolean = false
    ): List<String> {
        if (!expect.containsKey(field)) {
            return emptyList()
        }
        val expectedElement: JsonElement = expect.getValue(field)
        val expected: String? = if (expectedElement is JsonNull) null else expectedElement.jsonPrimitive.content
        if (expected.equals(actual, ignoreCase = ignoreCase)) {
            return emptyList()
        }
        val prefix: String = if (where.isEmpty()) "" else "$where: "
        return listOf("${prefix}$field ${expected ?: "null"}≠${actual ?: "null"}")
    }

    private fun refKindOf(transaction: ParsedTransaction, normalizedText: String): String {
        if (transaction.reference == null) {
            return "none"
        }
        return when (transaction.channel) {
            TransactionChannel.UPI -> "upi"
            TransactionChannel.IMPS -> "imps"
            TransactionChannel.NEFT -> "neft"
            else -> if (utrWord.containsMatchIn(normalizedText)) "utr" else "other"
        }
    }

    private fun loadCorpus(): List<CorpusLine> {
        val corpusDirectory: File = File(CORPUS_DIRECTORY)
        val files: Array<File> = assertNotNull(corpusDirectory.listFiles(), "missing $CORPUS_DIRECTORY")
        return files
            .filter { file -> file.name.endsWith(".jsonl") }
            .sortedBy { file -> file.name }
            .flatMap { file ->
                file.readLines()
                    .withIndex()
                    .filter { indexed -> indexed.value.isNotBlank() && !indexed.value.trimStart().startsWith("#") }
                    .map { indexed -> parseLine(file.name, indexed.index + 1, indexed.value) }
            }
    }

    private fun parseLine(fileName: String, lineNumber: Int, line: String): CorpusLine {
        val obj: JsonObject = Json.parseToJsonElement(line).jsonObject
        val id: String = obj.getValue("id").jsonPrimitive.content
        val input: TransactionAlertInput = TransactionAlertInput(
            sourceId = "corpus-$id",
            sourcePackage = obj["package"]?.jsonPrimitive?.content ?: DEFAULT_PACKAGE,
            title = obj.getValue("title").jsonPrimitive.content,
            text = obj.getValue("text").jsonPrimitive.content,
            postedAtEpochMs = obj["postedAt"]?.jsonPrimitive?.long ?: 0L
        )
        return CorpusLine(
            fileName = fileName,
            lineNumber = lineNumber,
            id = id,
            pattern = obj.getValue("pattern").jsonPrimitive.content,
            kind = obj.getValue("kind").jsonPrimitive.content,
            input = input,
            expect = obj.getValue("expect").jsonObject,
            gap = obj["gap"]?.jsonPrimitive?.content
        )
    }

    private data class CorpusLine(
        val fileName: String,
        val lineNumber: Int,
        val id: String,
        val pattern: String,
        val kind: String,
        val input: TransactionAlertInput,
        val expect: JsonObject,
        val gap: String?
    )

    private companion object {
        const val CORPUS_DIRECTORY: String = "src/test/resources/parser-corpus"
        const val DEFAULT_PACKAGE: String = "com.android.messaging"
        const val KIND_TX: String = "tx"
        const val KIND_STATEMENT: String = "statement"
        const val KIND_INFO: String = "info"
        const val KIND_NOISE: String = "noise"
        const val KIND_KNOWN_GAP: String = "known-gap"
        const val FIELD_PAYEE: String = "payee"
        const val MIN_NOISE_LINES: Int = 10
        const val MIN_PAYEE_ACCURACY: Double = 0.95
        val suspiciousMerchant: Regex = Regex(
            """https?://|\bwww\.|\b(?:date|url|ref|utr|avl|balance)\b""",
            RegexOption.IGNORE_CASE
        )
        val utrWord: Regex = Regex("""\butr\b""", RegexOption.IGNORE_CASE)
    }
}
