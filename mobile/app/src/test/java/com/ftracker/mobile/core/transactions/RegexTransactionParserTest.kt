package com.ftracker.mobile.core.transactions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RegexTransactionParserTest {
    private val parser: RegexTransactionParser = RegexTransactionParser()

    @Test
    fun parseHdfcUpiDebit(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET. Avl Bal: Rs. 23,450.00"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.DEBIT, actualTransaction.type)
        assertEquals(45000L, actualTransaction.amountMinor)
        assertEquals(TransactionChannel.UPI, actualTransaction.channel)
        assertEquals("1234", actualTransaction.instrument.lastDigits)
        assertEquals("HDFC", actualTransaction.sourceBankCode)
        assertEquals("BIGBASKET", actualTransaction.merchantName)
        assertEquals("412839", actualTransaction.reference)
    }

    @Test
    fun parseAxisUpiDebit(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "AXISBK",
            text = "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.DEBIT, actualTransaction.type)
        assertEquals(12000L, actualTransaction.amountMinor)
        assertEquals(TransactionChannel.UPI, actualTransaction.channel)
        assertEquals("OLA-CABS", actualTransaction.merchantName)
    }

    @Test
    fun parseSbiUpiDebit(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "SBIBNK",
            text = "Rs.500 transferred through UPI Ref 412345678901 to ZOMATO."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.DEBIT, actualTransaction.type)
        assertEquals(50000L, actualTransaction.amountMinor)
        assertEquals("SBI", actualTransaction.sourceBankCode)
    }

    @Test
    fun parseSbiCreditCardSpentWithLookalikeUnicode(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "SBICARD",
            text = "Rs.70.00 𝗌𝗉𝖾𝗇𝗍 𝗈𝗇 𝗒𝗈𝗎𝗋 𝖲𝖡𝖨 𝖢𝗋𝖾𝖽𝗂𝗍 𝖢𝖺𝗋𝖽 𝖾𝗇𝖽𝗂𝗇𝗀 with 4028 at MANISHKUMARSOSUNILKU on 12-07-26 via UPI (Ref No. 619347360282). 𝖳𝗋𝗑𝗇. 𝗇𝗈𝗍 𝖽𝗈𝗇𝖾 𝖻𝗒 𝗒𝗈𝗎? 𝖱𝖾𝗉𝗈𝗋𝗍 𝖺𝗍 https://sbicard.com/Dispute"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.DEBIT, actualTransaction.type)
        assertEquals(7000L, actualTransaction.amountMinor)
        assertEquals(TransactionChannel.UPI, actualTransaction.channel)
        assertEquals("SBI", actualTransaction.sourceBankCode)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, actualTransaction.instrument.type)
        assertEquals("4028", actualTransaction.instrument.lastDigits)
        assertEquals("MANISHKUMARSOSUNILKU", actualTransaction.merchantName)
        assertEquals("619347360282", actualTransaction.reference)
    }

    @Test
    fun parseSbiCreditCardSpentAscii(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "SBICARD",
            text = "Rs.70.00 spent on your SBI Credit Card ending with 4028 at MANISHKUMARSOSUNILKU on 12-07-26 via UPI (Ref No. 619347360282)."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals("SBI", actualTransaction.sourceBankCode)
        assertEquals("4028", actualTransaction.instrument.lastDigits)
        assertEquals("MANISHKUMARSOSUNILKU", actualTransaction.merchantName)
        assertEquals("619347360282", actualTransaction.reference)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, actualTransaction.instrument.type)
    }

    @Test
    fun parseGenericCreditWithBalance(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "BANK",
            text = "INR 2,000.50 credited to A/c XX9876. Available Bal INR 10,000.75"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.CREDIT, actualTransaction.type)
        assertEquals(200050L, actualTransaction.amountMinor)
        assertEquals(1000075L, actualTransaction.availableBalanceMinor)
        assertEquals("9876", actualTransaction.instrument.lastDigits)
    }

    @Test
    fun ignorePromotionalCreditCardOffer(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "BANK",
            text = "Get a pre-approved credit card offer and spend Rs.5000 to earn vouchers."
        )
        val result: TransactionParseResult = parser.parseResult(input)
        assertFalse(result.isFinancialCandidate)
        assertNull(result.transaction)
    }

    @Test
    fun ignoreUnrelatedNotificationWithoutTransactionSignal(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "WhatsApp",
            text = "Hello, are we still meeting tonight?"
        )
        val result: TransactionParseResult = parser.parseResult(input)
        assertFalse(result.isFinancialCandidate)
        assertNull(result.transaction)
    }

    @Test
    fun keepUnmatchedFinanceLikeAlertAsCandidate(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "UNKNOWNBK",
            text = "Rs.250.00 debited for mystery rail XYZ-999."
        )
        val result: TransactionParseResult = parser.parseResult(input)
        assertTrue(result.isFinancialCandidate)
        assertNull(result.transaction)
    }

    @Test
    fun parseCreditCardStatement(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "HDFCBK",
            text = "Your statement for HDFC Bank Card ending XX1234 for Rs.45,000.00 is generated. Min amount due is Rs.4,500. Payment due date is 28 Mar 2026."
        )
        val result: TransactionParseResult = parser.parseResult(input)
        assertTrue(result.isFinancialCandidate)
        assertNull(result.transaction)
        val statement: ParsedStatement = assertNotNull(result.statement)
        assertEquals(4500000L, statement.totalDueMinor)
        assertEquals(450000L, statement.minimumDueMinor)
        assertEquals("1234", statement.lastDigits)
        assertEquals("HDFC", statement.sourceBankCode)
        assertTrue(statement.dueDateEpochMs > 0L)
    }

    private fun createInput(title: String, text: String): TransactionAlertInput {
        return TransactionAlertInput(
            sourceId = "test-key",
            sourcePackage = "com.android.messaging",
            title = title,
            text = text,
            postedAtEpochMs = 0L
        )
    }
}
