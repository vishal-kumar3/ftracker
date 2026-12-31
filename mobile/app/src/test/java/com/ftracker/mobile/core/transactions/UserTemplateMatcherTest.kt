package com.ftracker.mobile.core.transactions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UserTemplateMatcherTest {
    private val parser: RegexTransactionParser = RegexTransactionParser()
    private val teachText: String =
        "Mystery rail: Rs 250.00 debited for asha.test@okaxis. Mask XX2468. Date 12-12-26. Ref 600000002468"
    private val siblingText: String =
        "Mystery rail: Rs 99.50 debited for asha.test@okaxis. Mask XX2468. Date 13-12-26. Ref 600000002469"

    @Test
    fun builtInParserMissesTeachFixture(): Unit {
        val result: TransactionParseResult = parser.parseResult(teachInput())
        assertTrue(result.isFinancialCandidate)
        assertNull(result.transaction)
    }

    @Test
    fun buildTemplateSlotsAmountDirectionAccountPayeeRefAndAutoDate(): Unit {
        val input: TransactionAlertInput = teachInput()
        val normalized: String = parser.parseResult(input).normalizedText
        val spans: List<TeachSpan> = teachSpans(normalized)
        val template: String = assertNotNull(UserTemplateMatcher.buildTemplate(normalized, spans))
        assertTrue(template.contains("{AMOUNT}"))
        assertTrue(template.contains("{DIRECTION}"))
        assertTrue(template.contains("{ACCOUNT}"))
        assertTrue(template.contains("{PAYEE}"))
        assertTrue(template.contains("{REF}"))
        assertTrue(template.contains("{DATE}"))
        assertTrue(!template.contains("250.00"))
        assertTrue(!template.contains("asha.test@okaxis"))
        assertTrue(!template.contains("600000002468"))
    }

    @Test
    fun matchExtractsSlotsAsPaiseAndStaysSenderScoped(): Unit {
        val input: TransactionAlertInput = teachInput()
        val normalized: String = parser.parseResult(input).normalizedText
        val template: String = assertNotNull(
            UserTemplateMatcher.buildTemplate(normalized, teachSpans(normalized))
        )
        val templates: List<UserAlertTemplate> = listOf(
            UserAlertTemplate(sender = "Test Bank", template = template)
        )
        val taught: ParsedTransaction = assertNotNull(
            UserTemplateMatcher.match(input, normalized, templates)
        )
        assertEquals(25000L, taught.amountMinor)
        assertEquals(TransactionType.DEBIT, taught.type)
        assertEquals("2468", taught.instrument.lastDigits)
        assertEquals("asha.test@okaxis", taught.merchantName)
        assertEquals("600000002468", taught.reference)
        assertEquals(0.60, taught.confidence)
        val sibling: TransactionAlertInput = teachInput(text = siblingText, sourceId = "sib-1")
        val siblingNormalized: String = parser.parseResult(sibling).normalizedText
        val siblingTaught: ParsedTransaction = assertNotNull(
            UserTemplateMatcher.match(sibling, siblingNormalized, templates)
        )
        assertEquals(9950L, siblingTaught.amountMinor)
        assertEquals("600000002469", siblingTaught.reference)
        val otherSender: TransactionAlertInput = teachInput(title = "OTHERBK")
        val otherNormalized: String = parser.parseResult(otherSender).normalizedText
        assertNull(UserTemplateMatcher.match(otherSender, otherNormalized, templates))
    }

    @Test
    fun syntheticSampleUsesFixedFakeValues(): Unit {
        val sample: String = assertNotNull(
            UserTemplateMatcher.syntheticSample(
                template = "Mystery rail: Rs {AMOUNT} {DIRECTION} for {PAYEE}. Mask {ACCOUNT}. Date {DATE}. Ref {REF}",
                sender = "Test Bank"
            )
        )
        assertTrue(sample.contains("123.45"))
        assertTrue(sample.contains("SAMPLE SHOP"))
        assertTrue(sample.contains("XX1234"))
        assertTrue(sample.contains("600000000123"))
        assertTrue(!sample.contains("99.50"))
    }

    @Test
    fun amountAndDirectionOnlySampleDropsLeftoverIdentifiers(): Unit {
        val input: TransactionAlertInput = teachInput()
        val normalized: String = parser.parseResult(input).normalizedText
        val spans: List<TeachSpan> = listOf(
            spanOf(normalized, "250.00", TemplateSlot.AMOUNT),
            spanOf(normalized, "debited", TemplateSlot.DIRECTION)
        )
        val template: String = assertNotNull(UserTemplateMatcher.buildTemplate(normalized, spans))
        val sample: String = assertNotNull(UserTemplateMatcher.syntheticSample(template, "Test Bank"))
        assertFalse(sample.contains("asha.test@okaxis"))
        assertFalse(sample.contains("XX2468"))
        assertFalse(sample.contains("600000002468"))
        assertFalse(sample.contains("250.00"))
    }

    @Test
    fun parseAmountAcceptsTrailingPunctuation(): Unit {
        val text: String = "Mystery rail: Rs 250.00. debited for SAMPLE SHOP"
        val input: TransactionAlertInput = teachInput(text = text)
        val normalized: String = parser.parseResult(input).normalizedText
        val spans: List<TeachSpan> = listOf(
            spanOf(normalized, "250.00.", TemplateSlot.AMOUNT),
            spanOf(normalized, "debited", TemplateSlot.DIRECTION)
        )
        val taught: ParsedTransaction = assertNotNull(
            UserTemplateMatcher.parseTaught(input, normalized, spans)
        )
        assertEquals(25000L, taught.amountMinor)
        assertEquals(25000L, UserTemplateMatcher.parseAmount("250.00."))
        val template: String = assertNotNull(UserTemplateMatcher.buildTemplate(normalized, spans))
        val sibling: TransactionAlertInput = teachInput(
            text = "Mystery rail: Rs 99.50. debited for SAMPLE SHOP",
            sourceId = "punct-2"
        )
        val siblingNormalized: String = parser.parseResult(sibling).normalizedText
        val rematch: ParsedTransaction = assertNotNull(
            UserTemplateMatcher.match(
                sibling,
                siblingNormalized,
                listOf(UserAlertTemplate(sender = "Test Bank", template = template))
            )
        )
        assertEquals(9950L, rematch.amountMinor)
    }

    @Test
    fun dltSenderHeadersMatchTheSameStoredTemplate(): Unit {
        val input: TransactionAlertInput = teachInput(title = "AD-HDFCBK-S")
        val normalized: String = parser.parseResult(input).normalizedText
        val template: String = assertNotNull(
            UserTemplateMatcher.buildTemplate(normalized, teachSpans(normalized))
        )
        assertTrue(template.startsWith("HDFCBK"))
        assertFalse(template.contains("AD-HDFCBK-S"))
        val storedSender: String = UserTemplateMatcher.normalizeSender("AD-HDFCBK-S")
        assertEquals("HDFCBK", storedSender)
        assertEquals(storedSender, UserTemplateMatcher.normalizeSender("VM-HDFCBK-S"))
        val templates: List<UserAlertTemplate> = listOf(
            UserAlertTemplate(sender = storedSender, template = template)
        )
        assertNotNull(UserTemplateMatcher.match(input, normalized, templates))
        val otherOperator: TransactionAlertInput = teachInput(title = "VM-HDFCBK-S", sourceId = "dlt-2")
        val otherNormalized: String = parser.parseResult(otherOperator).normalizedText
        assertNotNull(UserTemplateMatcher.match(otherOperator, otherNormalized, templates))
    }

    @Test
    fun multiWordPayeeAndAccountSpansStayOneSlot(): Unit {
        val text: String = "Mystery rail: Rs 250.00 debited for SAMPLE SHOP from A/c XX2468"
        val input: TransactionAlertInput = teachInput(text = text)
        val normalized: String = parser.parseResult(input).normalizedText
        val spans: List<TeachSpan> = listOf(
            spanOf(normalized, "250.00", TemplateSlot.AMOUNT),
            spanOf(normalized, "debited", TemplateSlot.DIRECTION),
            spanOf(normalized, "SAMPLE SHOP", TemplateSlot.PAYEE),
            spanOf(normalized, "A/c XX2468", TemplateSlot.ACCOUNT)
        )
        val template: String = assertNotNull(UserTemplateMatcher.buildTemplate(normalized, spans))
        assertTrue(template.contains("{PAYEE}"))
        assertTrue(template.contains("{ACCOUNT}"))
        assertFalse(template.contains("SAMPLE SHOP"))
        assertFalse(template.contains("A/c XX2468"))
        val taught: ParsedTransaction = assertNotNull(
            UserTemplateMatcher.parseTaught(input, normalized, spans)
        )
        assertEquals("SAMPLE SHOP", taught.merchantName)
        assertEquals("2468", taught.instrument.lastDigits)
        val templates: List<UserAlertTemplate> = listOf(
            UserAlertTemplate(sender = "Test Bank", template = template)
        )
        val sibling: TransactionAlertInput = teachInput(
            text = "Mystery rail: Rs 99.50 debited for SAMPLE MART from A/c XX1357",
            sourceId = "multi-2"
        )
        val siblingNormalized: String = parser.parseResult(sibling).normalizedText
        val siblingTaught: ParsedTransaction = assertNotNull(
            UserTemplateMatcher.match(sibling, siblingNormalized, templates)
        )
        assertEquals("SAMPLE MART", siblingTaught.merchantName)
        assertEquals("1357", siblingTaught.instrument.lastDigits)
    }

    @Test
    fun tokenizeSplitsUpiSeparatorsButKeepsDatesTimesAndAmountsWhole(): Unit {
        val inputText: String = "UPI/P2M/436598765432/CHAI POINT. 31-12-26 10:15:00 Rs.1,200.00"
        val actualTokens: List<String> = UserTemplateMatcher.tokenize(inputText).map { token -> token.text }
        assertEquals(
            listOf("UPI", "P2M", "436598765432", "CHAI", "POINT.", "31-12-26", "10:15:00", "Rs.1,200.00"),
            actualTokens
        )
    }

    @Test
    fun tokenizeKeepsSenderHeadersAndAccountLabelWhole(): Unit {
        val actualTokens: List<String> = UserTemplateMatcher.tokenize("AD-HDFCBK-S A/c Ref:123456 NEFT-ACME")
            .map { token -> token.text }
        assertEquals(listOf("AD-HDFCBK-S", "A/c", "Ref", "123456", "NEFT", "ACME"), actualTokens)
    }

    @Test
    fun foreignCurrencyAlertsCannotBeTaughtAsRupees(): Unit {
        val text: String = "Mystery rail: USD 14.99 debited for SAMPLE SHOP"
        val input: TransactionAlertInput = teachInput(text = text)
        val normalized: String = parser.parseResult(input).normalizedText
        val spans: List<TeachSpan> = listOf(
            spanOf(normalized, "14.99", TemplateSlot.AMOUNT),
            spanOf(normalized, "debited", TemplateSlot.DIRECTION)
        )
        assertNull(UserTemplateMatcher.parseTaught(input, normalized, spans))
    }

    @Test
    fun templateTaughtWithSplitUpiTokensMatchesSiblingAlerts(): Unit {
        val text: String = "Mystery rail: Rs 250.00 debited via UPI/P2M/436598765432/CHAI POINT."
        val input: TransactionAlertInput = teachInput(text = text)
        val normalized: String = parser.parseResult(input).normalizedText
        val spans: List<TeachSpan> = listOf(
            spanOf(normalized, "250.00", TemplateSlot.AMOUNT),
            spanOf(normalized, "debited", TemplateSlot.DIRECTION),
            spanOf(normalized, "436598765432", TemplateSlot.REF),
            spanOf(normalized, "CHAI POINT.", TemplateSlot.PAYEE)
        )
        val template: String = assertNotNull(UserTemplateMatcher.buildTemplate(normalized, spans))
        assertTrue(template.contains("UPI/P2M/{REF}/{PAYEE}"))
        val sibling: TransactionAlertInput = teachInput(
            text = "Mystery rail: Rs 99.50 debited via UPI/P2M/111222333444/BLUE TOKAI.",
            sourceId = "split-2"
        )
        val siblingNormalized: String = parser.parseResult(sibling).normalizedText
        val siblingTaught: ParsedTransaction = assertNotNull(
            UserTemplateMatcher.match(
                sibling,
                siblingNormalized,
                listOf(UserAlertTemplate(sender = "Test Bank", template = template))
            )
        )
        assertEquals(9950L, siblingTaught.amountMinor)
        assertEquals("111222333444", siblingTaught.reference)
        assertEquals("BLUE TOKAI", siblingTaught.merchantName)
    }

    private fun teachInput(
        title: String = "Test Bank",
        text: String = teachText,
        sourceId: String = "teach-1"
    ): TransactionAlertInput {
        return TransactionAlertInput(
            sourceId = sourceId,
            sourcePackage = "com.android.messaging",
            title = title,
            text = text,
            postedAtEpochMs = 1_700_000_000_000L
        )
    }

    private fun teachSpans(normalized: String): List<TeachSpan> {
        return listOf(
            spanOf(normalized, "250.00", TemplateSlot.AMOUNT),
            spanOf(normalized, "debited", TemplateSlot.DIRECTION),
            spanOf(normalized, "XX2468", TemplateSlot.ACCOUNT),
            spanOf(normalized, "asha.test@okaxis", TemplateSlot.PAYEE),
            spanOf(normalized, "600000002468", TemplateSlot.REF)
        )
    }

    private fun spanOf(text: String, token: String, slot: TemplateSlot): TeachSpan {
        val start: Int = text.indexOf(token)
        return TeachSpan(start = start, end = start + token.length, slot = slot)
    }
}
