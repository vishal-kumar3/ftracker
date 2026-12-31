package com.ftracker.mobile.core.transactions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RegexTransactionParserTest {
    @Test
    fun counterpartyFixtureRefundBillPaymentAndCreditParse(): Unit {
        val parser: RegexTransactionParser = RegexTransactionParser()
        val texts: List<String> = listOf(
            "Rs.450.00 refunded to A/c XX2468 from Test Shop on 15-Apr.",
            "Rs.450.00 bill payment from A/c XX2468 to Test Shop on 15-Apr.",
            "Rs.450.00 credited to A/c XX2468 by Test Shop on 15-Apr."
        )
        for (text: String in texts) {
            val result: TransactionParseResult = parser.parseResult(
                createInput(title = "HDFCBK", text = text)
            )
            assertNotNull(result.transaction, text)
        }
    }
    @Test
    fun explicitImpsReferenceSurvivesBothAlertFormats(): Unit {
        val debit = createInput(title = "HDFCBK", text = "Rs.123.45 debited from A/c XX1234 via IMPS Ref# 600000000123.")
        val credit = createInput(title = "SBIBNK", text = "Your a/c no. XX5678 is credited by Rs.123.45 - SAMPLE PAYEE (IMPS Ref# 600000000123)-SBI")
        val legs = listOf(debit, credit).map { RegexTransactionParser().parseResult(it).transaction!! }
        assertEquals(listOf(TransactionType.DEBIT, TransactionType.CREDIT), legs.map { it.type })
        assertEquals(listOf("1234", "5678"), legs.map { it.instrument.lastDigits })
        assertTrue(legs.all { it.channel == TransactionChannel.IMPS && it.reference == "600000000123" })
    }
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
            text = "Rs.70.00 𝗌𝗉𝖾𝗇𝗍 𝗈𝗇 𝗒𝗈𝗎𝗋 𝖲𝖡𝖨 𝖢𝗋𝖾𝖽𝗂𝗍 𝖢𝖺𝗋𝖽 𝖾𝗇𝖽𝗂𝗇𝗀 with 6402 at SAMPLEMERCHANTSONAME on 12-07-26 via UPI (Ref No. 600000000103). 𝖳𝗋𝗑𝗇. 𝗇𝗈𝗍 𝖽𝗈𝗇𝖾 𝖻𝗒 𝗒𝗈𝗎? 𝖱𝖾𝗉𝗈𝗋𝗍 𝖺𝗍 https://sbicard.com/Dispute"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.DEBIT, actualTransaction.type)
        assertEquals(7000L, actualTransaction.amountMinor)
        assertEquals(TransactionChannel.UPI, actualTransaction.channel)
        assertEquals("SBI", actualTransaction.sourceBankCode)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, actualTransaction.instrument.type)
        assertEquals("6402", actualTransaction.instrument.lastDigits)
        assertEquals("SAMPLEMERCHANTSONAME", actualTransaction.merchantName)
        assertEquals("600000000103", actualTransaction.reference)
    }

    @Test
    fun parseSbiCreditCardSpentAscii(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "SBICARD",
            text = "Rs.70.00 spent on your SBI Credit Card ending with 6402 at SAMPLEMERCHANTSONAME on 12-07-26 via UPI (Ref No. 600000000103)."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals("SBI", actualTransaction.sourceBankCode)
        assertEquals("6402", actualTransaction.instrument.lastDigits)
        assertEquals("SAMPLEMERCHANTSONAME", actualTransaction.merchantName)
        assertEquals("600000000103", actualTransaction.reference)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, actualTransaction.instrument.type)
    }

    @Test
    fun parseSbiCreditCardSpentAsCardUnlessTextSaysUpi(): Unit {
        val cardInput: TransactionAlertInput = createInput(
            title = "VM-SBICRD-S",
            sourcePackage = "com.android.shell",
            text = "Rs.2,499.00 spent on your SBI Credit Card ending 5678 at AMAZON INDIA on 31/12/26. Ref No 9988776655."
        )
        val cardTransaction: ParsedTransaction = assertNotNull(parser.parseResult(cardInput).transaction)
        assertEquals(TransactionChannel.CARD, cardTransaction.channel)
        assertEquals(TransactionType.DEBIT, cardTransaction.type)
        assertEquals(249900L, cardTransaction.amountMinor)
        assertEquals("5678", cardTransaction.instrument.lastDigits)
        assertEquals("AMAZON INDIA", cardTransaction.merchantName)
        assertEquals("9988776655", cardTransaction.reference)
        val upiInput: TransactionAlertInput = createInput(
            title = "VM-SBICRD-S",
            text = "Rs.2,499.00 spent on your SBI Credit Card ending 5678 at AMAZON INDIA on 31/12/26 via UPI Ref No 9988776655."
        )
        val upiTransaction: ParsedTransaction = assertNotNull(parser.parseResult(upiInput).transaction)
        assertEquals(TransactionChannel.UPI, upiTransaction.channel)
    }

    @Test
    fun parseIciciNeftCreditWithInfoPayeeAndBalance(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "JD-ICICIB-S",
            sourcePackage = "com.android.shell",
            text = "Dear Customer, Acct XX9012 is credited with Rs 45,000.00 on 31-Dec-26 info: NEFT-ACME TECH SOLUTIONS. Avl Bal Rs 57,450.00."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parseResult(input).transaction)
        assertEquals(TransactionType.CREDIT, actualTransaction.type)
        assertEquals(4_500_000L, actualTransaction.amountMinor)
        assertEquals("ICICI", actualTransaction.sourceBankCode)
        assertEquals("9012", actualTransaction.instrument.lastDigits)
        assertEquals("ACME TECH SOLUTIONS", actualTransaction.merchantName)
        assertEquals(TransactionChannel.NEFT, actualTransaction.channel)
        assertEquals(5_745_000L, actualTransaction.availableBalanceMinor)
    }

    @Test
    fun parseAxisUpiP2mDebitWithReferenceAndMerchant(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "AX-AXISBK-S",
            sourcePackage = "com.android.shell",
            text = "INR 120.00 debited from A/c no. XX4321 on 31-12-26 at 10:15:00. Info: UPI/P2M/436598765432/CHAI POINT."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parseResult(input).transaction)
        assertEquals(TransactionType.DEBIT, actualTransaction.type)
        assertEquals(12_000L, actualTransaction.amountMinor)
        assertEquals("AXIS", actualTransaction.sourceBankCode)
        assertEquals("4321", actualTransaction.instrument.lastDigits)
        assertEquals(TransactionChannel.UPI, actualTransaction.channel)
        assertEquals("436598765432", actualTransaction.reference)
        assertEquals("CHAI POINT", actualTransaction.merchantName)
    }

    @Test
    fun retainTrustedUnparsedHindiAndForeignCurrencyAlertsAsCandidates(): Unit {
        val hindi: TransactionParseResult = parser.parseResult(
            createInput(
                title = "AD-HDFCBK-S",
                sourcePackage = "com.android.shell",
                text = "आपके खाते **1234 से ₹350.00 का भुगतान ज़ोमैटो को किया गया।"
            )
        )
        assertTrue(hindi.isFinancialCandidate)
        assertNull(hindi.transaction)
        assertNull(hindi.noiseReason)
        val foreign: TransactionParseResult = parser.parseResult(
            createInput(
                title = "AD-HDFCBK-S",
                sourcePackage = "com.android.shell",
                text = "Alert for A/c **1234: Payment processed successfully for your recurring subscription at SAMPLE SHOP PRIVATE LIMITED with reference number ABC1234567890 amount USD 14.99"
            )
        )
        assertTrue(foreign.isFinancialCandidate)
        assertNull(foreign.transaction)
        assertNull(foreign.statement)
        assertNull(foreign.noiseReason)
    }

    @Test
    fun parseSliceCreditCardSpent(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "SLICE",
            text = "Rs. 124 spent on your credit card xx1357 at TESTMERCHANT on 16-Jul-26 (UPI Ref: 616982957103). Not you? Call 080-4832-9999 - slice"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.DEBIT, actualTransaction.type)
        assertEquals(12400L, actualTransaction.amountMinor)
        assertEquals("SLICE", actualTransaction.sourceBankCode)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, actualTransaction.instrument.type)
        assertEquals("1357", actualTransaction.instrument.lastDigits)
        assertEquals("TESTMERCHANT", actualTransaction.merchantName)
        assertEquals("616982957103", actualTransaction.reference)
        assertEquals(TransactionChannel.UPI, actualTransaction.channel)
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
    fun parseGenericRefundWithMerchant(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "HDFCBK",
            text = "Rs.499.00 has been refunded to your credit card XX1234 from AMAZON on 18-Jul-26."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.CREDIT, actualTransaction.type)
        assertEquals(49900L, actualTransaction.amountMinor)
        assertEquals("1234", actualTransaction.instrument.lastDigits)
        assertEquals("AMAZON", actualTransaction.merchantName)
        assertTrue(MoneyInSignals.isRefundText(actualTransaction.rawText))
    }

    @Test
    fun parseGenericCashbackOnCreditCard(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "HDFCBK",
            text = "Rs.50.00 cashback has been credited to your credit card XX1234 on 13-Aug-26."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.CREDIT, actualTransaction.type)
        assertEquals(5000L, actualTransaction.amountMinor)
        assertEquals("1234", actualTransaction.instrument.lastDigits)
        assertEquals(CaptureKind.CASHBACK, MoneyInSignals.classify(actualTransaction.rawText))
    }

    @Test
    fun parseGenericMoneyInWithoutBalance(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "SBIBNK",
            text = "INR 25,000.00 credited to A/c XX4321 from EMPLOYER PVT LTD on 01-Jul-26."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.CREDIT, actualTransaction.type)
        assertEquals(2_500_000L, actualTransaction.amountMinor)
        assertEquals("4321", actualTransaction.instrument.lastDigits)
        assertEquals("EMPLOYER PVT LTD", actualTransaction.merchantName)
        assertNull(actualTransaction.availableBalanceMinor)
        assertFalse(MoneyInSignals.isRefundText(actualTransaction.rawText))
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
    fun parseHdfcUpiDebitWithRupeeSign(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "HDFCBK",
            text = "₹450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET. Avl Bal: ₹ 23,450.00"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.DEBIT, actualTransaction.type)
        assertEquals(45000L, actualTransaction.amountMinor)
        assertEquals(TransactionChannel.UPI, actualTransaction.channel)
        assertEquals("1234", actualTransaction.instrument.lastDigits)
        assertEquals("HDFC", actualTransaction.sourceBankCode)
        assertEquals("BIGBASKET", actualTransaction.merchantName)
    }

    @Test
    fun parseGpayPaidRupeeToMerchant(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "GPay",
            text = "Paid ₹120 to OLA CABS using HDFC Bank"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.DEBIT, actualTransaction.type)
        assertEquals(12000L, actualTransaction.amountMinor)
        assertEquals(TransactionChannel.UPI, actualTransaction.channel)
        assertEquals("OLA CABS", actualTransaction.merchantName)
    }

    @Test
    fun parseVpaAsMerchantWithoutCreatingReference(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "GPay",
            text = "Paid ₹120 to 9876543210@ybl using HDFC Bank"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals("9876543210@ybl", actualTransaction.merchantName)
        assertNull(actualTransaction.reference)
    }

    @Test
    fun keepIciciInfoTextAsMerchantWithoutCreatingReference(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "ICICIBK",
            text = "Your ICICI Bank Credit Card XX9264 has been used for a transaction of INR 1185.00. Info: UPI Lite."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals("UPI Lite", actualTransaction.merchantName)
        assertNull(actualTransaction.reference)
    }

    @Test
    fun keepRupeeUnmatchedAsFinancialCandidate(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "PhonePe",
            text = "Paid ₹250 for mystery rail XYZ-999."
        )
        val result: TransactionParseResult = parser.parseResult(input)
        assertTrue(result.isFinancialCandidate)
        assertNull(result.transaction)
    }

    @Test
    fun keepDebitThatMentionsDiscount(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "SWIGGY",
            text = "Rs.250.00 debited at SWIGGY. 10% discount applied."
        )
        val result: TransactionParseResult = parser.parseResult(input)
        assertTrue(result.isFinancialCandidate)
        assertNotNull(result.transaction)
    }

    @Test
    fun ignoreNonPaymentNoiseFromDeviceInbox(): Unit {
        val fixtures: List<Pair<String, String>> = listOf(
            "Groww" to "Report: Statement of Accounts of Funds",
            "slice" to "Your slice credit card statement for August 2026 is ready",
            "Lenskart" to "POP MART x Labubu Has Arrived! From playful designs to statement-making styles, your next favourite pair is here.",
            "SBI Rewardz" to "E-statement: You have 336 Points worth Rs.84 as on 30, June 2026",
            "Flipkart Saathi" to "Superfast Refund in just 2 mins. Amount : 1641.0 Transferred to : UPI Account. View your updated bank account statement.",
            "JX-JIOSVC-S" to "Jiotunes song has been changed as per the request received from you. Charges : Rs 0.0 To Deactivate, please Call or SMS STOP.",
            "AD-SLCBNK-S" to "Your repayment of Rs.1,000 has failed. Any amount deducted would be credited back in 5-7 days to your original source account. Please try again - slice"
        )
        for ((title, text) in fixtures) {
            val result: TransactionParseResult = parser.parseResult(createInput(title = title, text = text))
            assertFalse(result.isFinancialCandidate, "expected ignore for: $title")
            assertNull(result.transaction, title)
            assertNull(result.statement, title)
        }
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
        assertEquals(istStartOfDay(2026, 3, 28), statement.dueDateEpochMs)
        assertNull(statement.statementDateEpochMs)
    }

    @Test
    fun parseGeneratedStatementTakesPostDayAsStatementDate(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "HDFCBK",
            text = "Your statement for HDFC Bank Card ending XX1234 for Rs.45,000.00 is generated. Min amount due is Rs.4,500. Payment due date is 28 Mar 2026.",
            postedAtEpochMs = istWallClock(2026, 3, 7, 23, 50)
        )
        val actualStatement: ParsedStatement = assertNotNull(parser.parseResult(input).statement)
        assertEquals(istStartOfDay(2026, 3, 7), actualStatement.statementDateEpochMs)
    }

    @Test
    fun parsePrintedStatementDateWinsOverPostDay(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "AXISBK",
            text = "Axis Bank Credit Card XX5678: Statement date 02-Aug-2026. Total Due: Rs.8,500.00. Pay by 20 Aug 2026. Statement is generated.",
            postedAtEpochMs = istWallClock(2026, 8, 4, 10, 0)
        )
        val actualStatement: ParsedStatement = assertNotNull(parser.parseResult(input).statement)
        assertEquals(istStartOfDay(2026, 8, 2), actualStatement.statementDateEpochMs)
        assertEquals(istStartOfDay(2026, 8, 20), actualStatement.dueDateEpochMs)
    }

    @Test
    fun parseBillAppSmartStatement(): Unit {
        val input: TransactionAlertInput = TransactionAlertInput(
            sourceId = "test-key",
            sourcePackage = "com.example.billapp",
            title = "Bill app",
            text = "New smart statement for your HDFC Bank XXXX-1234. Your October's statement is here. Bill amount: ₹12,345.67 Due date: November 9, 2026",
            postedAtEpochMs = istWallClock(2026, 10, 20, 9, 0)
        )
        val actualStatement: ParsedStatement = assertNotNull(parser.parseResult(input).statement)
        assertEquals(1234567L, actualStatement.totalDueMinor)
        assertEquals(istStartOfDay(2026, 11, 9), actualStatement.dueDateEpochMs)
        assertEquals("1234", actualStatement.lastDigits)
        assertEquals("HDFC", actualStatement.sourceBankCode)
        assertNull(actualStatement.minimumDueMinor)
        assertNull(actualStatement.statementDateEpochMs)
    }

    @Test
    fun parseUpiAppBillGeneratedWithoutDigits(): Unit {
        val input: TransactionAlertInput = TransactionAlertInput(
            sourceId = "test-key",
            sourcePackage = "com.example.upiapp",
            title = "UPI app",
            text = "Credit Card bill from SLICE Credit Card of ₹1,234.56 is now generated. Due in 15 days 2026-10-20",
            postedAtEpochMs = istWallClock(2026, 10, 5, 18, 30)
        )
        val actualStatement: ParsedStatement = assertNotNull(parser.parseResult(input).statement)
        assertEquals(123456L, actualStatement.totalDueMinor)
        assertEquals(istStartOfDay(2026, 10, 20), actualStatement.dueDateEpochMs)
        assertEquals(istStartOfDay(2026, 10, 5), actualStatement.statementDateEpochMs)
        assertNull(actualStatement.lastDigits)
        assertEquals("SLICE", actualStatement.sourceBankCode)
    }

    @Test
    fun parseStatementDueDateFormats(): Unit {
        val fixtures: List<Pair<String, Long>> = listOf(
            "New smart statement for your HDFC Bank XXXX-1234. Bill amount: ₹500.00 Due date: Nov 9, 2026" to istStartOfDay(2026, 11, 9),
            "New smart statement for your HDFC Bank XXXX-1234. Bill amount: ₹500.00 Due date: 9th November, 2026" to istStartOfDay(2026, 11, 9),
            "New smart statement for your HDFC Bank XXXX-1234. Bill amount: ₹500.00 Due date: 22nd November, 2026" to istStartOfDay(2026, 11, 22),
            "Your Axis Bank Credit Card XX5678 statement is generated. Total Due: Rs.500.00. Pay by 20 AUGUST 2026." to istStartOfDay(2026, 8, 20),
            "Your Kotak Credit Card XX7788 bill of INR 500 is generated. Pay by 2026-08-22." to istStartOfDay(2026, 8, 22)
        )
        for ((text, expectedDue) in fixtures) {
            val actualStatement: ParsedStatement? = parser.parseResult(createInput(title = "Bank", text = text)).statement
            assertEquals(expectedDue, actualStatement?.dueDateEpochMs, text)
        }
    }

    @Test
    fun ignoreEmiConversionOfferAsStatement(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "HDFCBK",
            text = "Your HDFC Bank Credit Card XX1234 bill of Rs.12,345.00 as on 01 Oct 2026 is eligible for conversion to EMI. Pay by 20 Oct 2026 to convert."
        )
        val result: TransactionParseResult = parser.parseResult(input)
        assertNull(result.statement)
        assertNull(result.transaction)
    }

    @Test
    fun parseSbiTotalAmountDueStatement(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "SBICARD",
            text = "Total Amount Due for your SBI Card XX6402 is Rs.12,345.00. Minimum Amount Due is Rs.1,234. Payment Due Date: 05/08/2026."
        )
        val statement: ParsedStatement = assertNotNull(parser.parseResult(input).statement)
        assertEquals(1234500L, statement.totalDueMinor)
        assertEquals(123400L, statement.minimumDueMinor)
        assertEquals("6402", statement.lastDigits)
        assertEquals("SBI", statement.sourceBankCode)
        assertTrue(statement.dueDateEpochMs > 0L)
    }

    @Test
    fun parseAxisStatementPayBy(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "AXISBK",
            text = "Your Axis Bank Credit Card XX5678 statement is generated. Total Due: Rs.8,500.00. Min Due: Rs.850. Pay by 20 Aug 2026."
        )
        val statement: ParsedStatement = assertNotNull(parser.parseResult(input).statement)
        assertEquals(850000L, statement.totalDueMinor)
        assertEquals(85000L, statement.minimumDueMinor)
        assertEquals("5678", statement.lastDigits)
        assertEquals("AXIS", statement.sourceBankCode)
    }

    @Test
    fun parseIciciStatementMinAmtDue(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "ICICIBK",
            text = "ICICI Bank Credit Card XX9264 Statement. Total Amount Due Rs.5,000.00. Min Amt Due Rs.500. Payment Due Date 15-Aug-2026."
        )
        val statement: ParsedStatement = assertNotNull(parser.parseResult(input).statement)
        assertEquals(500000L, statement.totalDueMinor)
        assertEquals(50000L, statement.minimumDueMinor)
        assertEquals("9264", statement.lastDigits)
        assertEquals("ICICI", statement.sourceBankCode)
    }

    @Test
    fun parseBillOfAmountPayableStatement(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "KOTAKB",
            text = "Your Kotak Credit Card XX7788 bill of INR 6,250.50 is generated. MAD Rs.625. Pay by 22 Aug, 2026."
        )
        val statement: ParsedStatement = assertNotNull(parser.parseResult(input).statement)
        assertEquals(625050L, statement.totalDueMinor)
        assertEquals(62500L, statement.minimumDueMinor)
        assertEquals("7788", statement.lastDigits)
        assertEquals("KOTAK", statement.sourceBankCode)
        assertTrue(statement.dueDateEpochMs > 0L)
    }

    @Test
    fun parseHdfcCreditCardDebitedTowardsMerchant(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "HDFCBK",
            text = "Rs.2541.00 is debited from your HDFC Bank Credit Card ending 5521 towards Swiggy on 13 Mar, 2026 at 10:07:49."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.DEBIT, actualTransaction.type)
        assertEquals(254100L, actualTransaction.amountMinor)
        assertEquals("HDFC", actualTransaction.sourceBankCode)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, actualTransaction.instrument.type)
        assertEquals("5521", actualTransaction.instrument.lastDigits)
        assertEquals("Swiggy", actualTransaction.merchantName)
    }

    @Test
    fun parseHdfcRupayCreditCardUpiDebit(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "HDFCBK",
            text = "Rs.20.00 has been debited from your HDFC Bank RuPay Credit Card XX4719 to paytm.s000ek@pty on 01-03-26. Your UPI transaction reference number is 00000000000001."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(2000L, actualTransaction.amountMinor)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, actualTransaction.instrument.type)
        assertEquals("4719", actualTransaction.instrument.lastDigits)
        assertEquals(TransactionChannel.UPI, actualTransaction.channel)
        assertEquals("00000000000001", actualTransaction.reference)
    }

    @Test
    fun parseUpiReferenceNumberIsWording(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "YESBNK",
            text = "Rs.505.00 debited from YES BANK Account XX5678 towards dupshop@ybl. UPI transaction reference number is 998877665511."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals("998877665511", actualTransaction.reference)
    }

    @Test
    fun parseSbiCreditCardSpentEndingWithoutWithOrRef(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "SBICARD",
            text = "Rs.764.00 spent on your SBI Credit Card ending 3817 at AMAZONPAYINDIAPRIVATET on 01/03/26."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(76400L, actualTransaction.amountMinor)
        assertEquals("3817", actualTransaction.instrument.lastDigits)
        assertEquals("AMAZONPAYINDIAPRIVATET", actualTransaction.merchantName)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, actualTransaction.instrument.type)
    }

    @Test
    fun parseIciciCreditCardUsedForTransaction(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "ICICIBK",
            text = "Dear Customer, Your ICICI Bank Credit Card XX9264 has been used for a transaction of INR 1185.00 on Sep 18, 2023 at 01:46:33. Info: UPI-362xxxxx-2497-PAxxx-SH."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(118500L, actualTransaction.amountMinor)
        assertEquals("ICICI", actualTransaction.sourceBankCode)
        assertEquals("9264", actualTransaction.instrument.lastDigits)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, actualTransaction.instrument.type)
        assertNull(actualTransaction.merchantName)
        assertNull(actualTransaction.reference)
        assertEquals(
            java.time.ZonedDateTime.of(
                2023, 9, 18, 1, 46, 33, 0,
                java.time.ZoneId.of("Asia/Kolkata")
            ).toInstant().toEpochMilli(),
            actualTransaction.occurredAtEpochMs
        )
        assertFalse(actualTransaction.isTimeUnknown)
    }

    @Test
    fun parseIciciInfoKeepsRealMerchant(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "ICICIBK",
            text = "Dear Customer, Your ICICI Bank Credit Card XX9264 has been used for a transaction of INR 1185.00 on Sep 18, 2023 at 01:46:33. Info: SWIGGY."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals("SWIGGY", actualTransaction.merchantName)
        assertNull(actualTransaction.reference)
    }

    @Test
    fun parseKotakUpiCreditReceived(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "KOTAKB",
            text = "Received Rs.2000.00 in your Kotak Bank AC X1836 from yesbnk5@ybl on 03-03-26. UPI Ref:600000000104."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.CREDIT, actualTransaction.type)
        assertEquals(200000L, actualTransaction.amountMinor)
        assertEquals("KOTAK", actualTransaction.sourceBankCode)
        assertEquals("1836", actualTransaction.instrument.lastDigits)
        assertEquals(TransactionChannel.UPI, actualTransaction.channel)
    }

    @Test
    fun parseKotakUpiDebitWithoutBalance(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "KOTAKB",
            text = "Rs.350.00 has been debited from your Kotak Bank AC X1836 to SWIGGY on 14-08-26. UPI Ref:600000000105."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.DEBIT, actualTransaction.type)
        assertEquals(35000L, actualTransaction.amountMinor)
        assertEquals("KOTAK", actualTransaction.sourceBankCode)
        assertEquals("1836", actualTransaction.instrument.lastDigits)
        assertEquals("SWIGGY", actualTransaction.merchantName)
        assertEquals(TransactionChannel.UPI, actualTransaction.channel)
        assertNull(actualTransaction.availableBalanceMinor)
    }

    @Test
    fun parseGenericDebitWithoutBalance(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "BANK",
            text = "INR 500 debited from A/c XX1234 towards MERCHANT."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.DEBIT, actualTransaction.type)
        assertEquals(50000L, actualTransaction.amountMinor)
        assertEquals("1234", actualTransaction.instrument.lastDigits)
        assertEquals("MERCHANT", actualTransaction.merchantName)
        assertNull(actualTransaction.sourceBankCode)
        assertNull(actualTransaction.availableBalanceMinor)
    }

    @Test
    fun parseAxisCreditCardSpent(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "AXISBK",
            text = "Rs.999.00 spent on your Axis Bank Credit Card XX1234 at AMAZON on 15-Jul-26. UPI Ref: 771122334455."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.DEBIT, actualTransaction.type)
        assertEquals(99900L, actualTransaction.amountMinor)
        assertEquals("AXIS", actualTransaction.sourceBankCode)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, actualTransaction.instrument.type)
        assertEquals("1234", actualTransaction.instrument.lastDigits)
        assertEquals("AMAZON", actualTransaction.merchantName)
        assertEquals("771122334455", actualTransaction.reference)
        assertEquals(TransactionChannel.UPI, actualTransaction.channel)
        val cardInput: TransactionAlertInput = createInput(
            title = "AXISBK",
            text = "Rs.999.00 spent on your Axis Bank Credit Card XX1234 at AMAZON."
        )
        val cardTransaction: ParsedTransaction = assertNotNull(parser.parseResult(cardInput).transaction)
        assertEquals(TransactionChannel.CARD, cardTransaction.channel)
    }

    @Test
    fun parseYesBankUpiDebit(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "YESBNK",
            text = "Rs.500.00 debited from YES BANK Account XX5678 towards swiggy@ybl. UPI Ref 998877665544."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(50000L, actualTransaction.amountMinor)
        assertEquals("YES", actualTransaction.sourceBankCode)
        assertEquals("5678", actualTransaction.instrument.lastDigits)
        assertEquals("swiggy@ybl", actualTransaction.merchantName)
        assertEquals(TransactionChannel.UPI, actualTransaction.channel)
    }

    @Test
    fun parseIdfcUpiDebit(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "IDFCFB",
            text = "Rs.180.00 debited from IDFC FIRST Bank A/c XX4567 via UPI to SWIGGY. UPI Ref: ABC123456789."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(18000L, actualTransaction.amountMinor)
        assertEquals("IDFC", actualTransaction.sourceBankCode)
        assertEquals("4567", actualTransaction.instrument.lastDigits)
        assertEquals("SWIGGY", actualTransaction.merchantName)
    }

    @Test
    fun parseBobUpiDebit(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "BOBBNK",
            text = "Rs.100.00 debited from your Bank of Baroda A/c XX2222 for UPI/ZOMATO."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(10000L, actualTransaction.amountMinor)
        assertEquals("BOB", actualTransaction.sourceBankCode)
        assertEquals("2222", actualTransaction.instrument.lastDigits)
        assertEquals("ZOMATO", actualTransaction.merchantName)
    }

    @Test
    fun parsePnbUpiDebit(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "PNBSMS",
            text = "INR 300.00 has been debited from your PNB account XX3333 towards BIGBASKET."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(30000L, actualTransaction.amountMinor)
        assertEquals("PNB", actualTransaction.sourceBankCode)
        assertEquals("3333", actualTransaction.instrument.lastDigits)
        assertEquals("BIGBASKET", actualTransaction.merchantName)
    }

    @Test
    fun parseBhimReceivedInAccountFull(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "Bharat Interface for Money",
            text = "Received INR 15000.00 in your State Bank Of India account(XX7310) from SAMPLE PAYER (9000000005@axl). For further details, please check the transaction history on your BHIM app."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.CREDIT, actualTransaction.type)
        assertEquals(1_500_000L, actualTransaction.amountMinor)
        assertEquals("SBI", actualTransaction.sourceBankCode)
        assertEquals("7310", actualTransaction.instrument.lastDigits)
        assertEquals(PaymentInstrumentType.ACCOUNT, actualTransaction.instrument.type)
        assertEquals("SAMPLE PAYER", actualTransaction.merchantName)
    }

    @Test
    fun parseBhimReceivedInAccountTruncated(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "Bharat Interface for Money",
            text = "Received INR 3.00 in your State Bank Of India account(XX7310) from"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.CREDIT, actualTransaction.type)
        assertEquals(300L, actualTransaction.amountMinor)
        assertEquals("SBI", actualTransaction.sourceBankCode)
        assertEquals("7310", actualTransaction.instrument.lastDigits)
        assertNull(actualTransaction.merchantName)
    }

    @Test
    fun parseSliceRefundOfProcessed(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "AD-SLCBNK-S",
            text = "Refund of Rs. 388.68 from Uber has been successfully processed to your credit card xxxx1357 - slice"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.CREDIT, actualTransaction.type)
        assertEquals(38868L, actualTransaction.amountMinor)
        assertEquals("SLICE", actualTransaction.sourceBankCode)
        assertEquals("1357", actualTransaction.instrument.lastDigits)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, actualTransaction.instrument.type)
        assertEquals("Uber", actualTransaction.merchantName)
        assertTrue(MoneyInSignals.isRefundText(input.text))
    }

    @Test
    fun parseSliceCreditCardRepayment(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "AD-SLCBNK-T",
            text = "Repayment of Rs.1,567 received for the slice credit card. The amount has been credited to your card account - slice"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.CREDIT, actualTransaction.type)
        assertEquals(156700L, actualTransaction.amountMinor)
        assertEquals("SLICE", actualTransaction.sourceBankCode)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, actualTransaction.instrument.type)
    }

    @Test
    fun parseSbiAccountCreditedBy(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "AX-SBIUPI-S",
            text = "Dear UPI User, your A/c XXXXXX7310-credited by Rs.3000.00 on 18-07-26 transfer from DEMO SENDER Ref No 600000000101 -SBI"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.CREDIT, actualTransaction.type)
        assertEquals(300000L, actualTransaction.amountMinor)
        assertEquals("SBI", actualTransaction.sourceBankCode)
        assertEquals("7310", actualTransaction.instrument.lastDigits)
        assertEquals("DEMO SENDER", actualTransaction.merchantName)
        assertEquals("600000000101", actualTransaction.reference)
    }

    @Test
    fun parseCreditCardPaymentReceivedWithAvailableLimit(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "HDFCBK",
            text = "DEAR HDFCBANK CARDMEMBER, PAYMENT OF Rs. 5000.00 RECEIVED TOWARDS YOUR CREDIT CARD ENDING WITH 0518 ON 16-4-2025.YOUR AVAILABLE LIMIT IS RS. 420518"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.CREDIT, actualTransaction.type)
        assertEquals(500000L, actualTransaction.amountMinor)
        assertEquals("HDFC", actualTransaction.sourceBankCode)
        assertEquals("0518", actualTransaction.instrument.lastDigits)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, actualTransaction.instrument.type)
        assertEquals(42_051_800L, actualTransaction.availableBalanceMinor)
    }

    @Test
    fun parseCardIssuerRepaymentEmail(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "HDFC Bank",
            text = "We've received your repayment of ₹2,345.00 for the HDFC Bank credit card. Thank you for paying on time.",
            sourcePackage = "com.google.android.gm"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.CREDIT, actualTransaction.type)
        assertEquals(234500L, actualTransaction.amountMinor)
        assertEquals("HDFC", actualTransaction.sourceBankCode)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, actualTransaction.instrument.type)
        assertNull(actualTransaction.instrument.lastDigits)
        assertEquals(CaptureKind.REPAYMENT, MoneyInSignals.classify(actualTransaction.rawText))
    }

    @Test
    fun parseBankSmsOnlinePaymentCreditedToCard(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "AX-HDFCBK-S",
            text = "Online Payment of Rs.4,500.00 vide Ref# AB12CD34EF56 was credited to your card ending 1234 on 05-11-2026."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.CREDIT, actualTransaction.type)
        assertEquals(450000L, actualTransaction.amountMinor)
        assertEquals("HDFC", actualTransaction.sourceBankCode)
        assertEquals("1234", actualTransaction.instrument.lastDigits)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, actualTransaction.instrument.type)
        assertEquals("AB12CD34EF56", actualTransaction.reference)
        assertEquals(CaptureKind.REPAYMENT, MoneyInSignals.classify(actualTransaction.rawText))
    }

    @Test
    fun parseCcBillpayDebitAsBillPayment(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "Payment successful",
            text = "Your payment of Rs.3,000.00 to HDFC CC BILLPAY was successful. Ref No 612345678901",
            sourcePackage = "com.example.bankapp"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.DEBIT, actualTransaction.type)
        assertEquals(300000L, actualTransaction.amountMinor)
        assertEquals("HDFC CC BILLPAY", actualTransaction.merchantName)
        assertEquals("612345678901", actualTransaction.reference)
        assertNull(actualTransaction.instrument.lastDigits)
        assertEquals(CaptureKind.BILL_PAYMENT, MoneyInSignals.classify(actualTransaction.rawText))
    }

    @Test
    fun parseBillAppCardPaymentSuccessfulAsRepayment(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "Bill app",
            text = "Your HDFC Bank credit card payment was successful. Card: XXXX 1234. Amount paid: ₹4,500.00. UTR: 612345678901",
            sourcePackage = "com.example.billapp"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.CREDIT, actualTransaction.type)
        assertEquals(450000L, actualTransaction.amountMinor)
        assertEquals("HDFC", actualTransaction.sourceBankCode)
        assertEquals("1234", actualTransaction.instrument.lastDigits)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, actualTransaction.instrument.type)
        assertEquals("612345678901", actualTransaction.reference)
        assertEquals(CaptureKind.REPAYMENT, MoneyInSignals.classify(actualTransaction.rawText))
    }

    @Test
    fun parseTmpShouldBeSupportedCreditCorpus(): Unit {
        data class Fixture(
            val title: String,
            val text: String,
            val expectedAmountMinor: Long,
            val expectedLastDigits: String?
        )
        val fixtures: List<Fixture> = listOf(
            Fixture(
                title = "Bharat Interface for Money",
                text = "Received INR 3.00 in your State Bank Of India account(XX7310) from",
                expectedAmountMinor = 300L,
                expectedLastDigits = "7310"
            ),
            Fixture(
                title = "AD-SLCBNK-S",
                text = "Refund of Rs. 388.68 from Uber has been successfully processed to your credit card xxxx1357 - slice",
                expectedAmountMinor = 38868L,
                expectedLastDigits = "1357"
            ),
            Fixture(
                title = "Bharat Interface for Money",
                text = "Received INR 50.00 in your State Bank Of India account(XX7310) from",
                expectedAmountMinor = 5000L,
                expectedLastDigits = "7310"
            ),
            Fixture(
                title = "AD-SLCBNK-T",
                text = "Repayment of Rs.1,567 received for the slice credit card. The amount has been credited to your card account - slice",
                expectedAmountMinor = 156700L,
                expectedLastDigits = null
            ),
            Fixture(
                title = "AX-SBIUPI-S",
                text = "Dear UPI User, your A/c XXXXXX7310-credited by Rs.3000.00 on 18-07-26 transfer from DEMO SENDER Ref No 600000000101 -SBI",
                expectedAmountMinor = 300000L,
                expectedLastDigits = "7310"
            ),
            Fixture(
                title = "Bharat Interface for Money",
                text = "Received INR 28.83 in your State Bank Of India account(XX7310) from",
                expectedAmountMinor = 2883L,
                expectedLastDigits = "7310"
            ),
            Fixture(
                title = "Bharat Interface for Money",
                text = "Received INR 15000.00 in your State Bank Of India account(XX7310) from SAMPLE PAYER (9000000005@axl). For further details, please check the transaction history on your BHIM app.",
                expectedAmountMinor = 1_500_000L,
                expectedLastDigits = "7310"
            )
        )
        for (fixture in fixtures) {
            val actualTransaction: ParsedTransaction = assertNotNull(
                parser.parse(createInput(title = fixture.title, text = fixture.text)),
                "expected parse for: ${fixture.text.take(80)}"
            )
            assertEquals(TransactionType.CREDIT, actualTransaction.type, fixture.text)
            assertEquals(fixture.expectedAmountMinor, actualTransaction.amountMinor, fixture.text)
            if (fixture.expectedLastDigits != null) {
                assertEquals(fixture.expectedLastDigits, actualTransaction.instrument.lastDigits, fixture.text)
            }
        }
    }

    @Test
    fun parseSbiNeftCredit(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "JD-SBIPSG-S",
            text = "Dear Customer, INR 50,000.00 credited to your A/c No XX7310 on 01/08/2026 through NEFT with UTR IBKL260801000001 by SAMPLE EMPLOYER PVT LTD, INFO: BATCHID:0034 NEFT//-SBI"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.CREDIT, actualTransaction.type)
        assertEquals(5_000_000L, actualTransaction.amountMinor)
        assertEquals(TransactionChannel.NEFT, actualTransaction.channel)
        assertEquals("SBI", actualTransaction.sourceBankCode)
        assertEquals("7310", actualTransaction.instrument.lastDigits)
        assertEquals("IBKL260801000001", actualTransaction.reference)
        assertEquals("SAMPLE EMPLOYER PVT LTD", actualTransaction.merchantName)
    }

    @Test
    fun parseSbiImpsCredit(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "JK-SBIPSG-T",
            text = "Dear Customer, Your a/c no. XXXXXXXX7310 is credited by Rs.5465.92 on 28-07-26 by a/c linked to mobile 6XXXXXX111-GROWW INVE (IMPS Ref# 600000000102)-SBI"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.CREDIT, actualTransaction.type)
        assertEquals(546592L, actualTransaction.amountMinor)
        assertEquals(TransactionChannel.IMPS, actualTransaction.channel)
        assertEquals("SBI", actualTransaction.sourceBankCode)
        assertEquals("7310", actualTransaction.instrument.lastDigits)
        assertEquals("GROWW INVE", actualTransaction.merchantName)
        assertEquals("600000000102", actualTransaction.reference)
    }

    @Test
    fun parseBhimStandingInstructionDebit(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "Bharat Interface for Money",
            text = "Rs. 1.00 has been debited from your account towards JioHotstar. Please check SI history for further details."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionType.DEBIT, actualTransaction.type)
        assertEquals(100L, actualTransaction.amountMinor)
        assertEquals("JioHotstar", actualTransaction.merchantName)
    }

    @Test
    fun parseHdfcUpiDebitUsesBodyDateNotPostedAt(): Unit {
        val postedAtEpochMs: Long = istWallClock(2026, 8, 14, 10, 30)
        val input: TransactionAlertInput = createInput(
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET. Avl Bal: Rs. 23,450.00",
            postedAtEpochMs = postedAtEpochMs
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(istStartOfDay(2026, 4, 15), actualTransaction.occurredAtEpochMs)
    }

    @Test
    fun sameDayDateOnlyAlertKeepsPostTime(): Unit {
        val postedAtEpochMs: Long = istWallClock(2026, 8, 14, 15, 42)
        val input: TransactionAlertInput = createInput(
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1234 on 14-AUG for UPI/412839-SAMPLE SHOP. Avl Bal: Rs. 23,450.00",
            postedAtEpochMs = postedAtEpochMs
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(postedAtEpochMs, actualTransaction.occurredAtEpochMs)
        assertFalse(actualTransaction.isTimeUnknown)
    }

    @Test
    fun sameDayDateOnlyAlertUsesIstDayNotUtcDay(): Unit {
        // 00:30 IST on 14 Aug is still 13 Aug in UTC; the alert's 14-AUG is the post day in IST.
        val postedAtEpochMs: Long = istWallClock(2026, 8, 14, 0, 30)
        val input: TransactionAlertInput = createInput(
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1234 on 14-AUG for UPI/412839-SAMPLE SHOP. Avl Bal: Rs. 23,450.00",
            postedAtEpochMs = postedAtEpochMs
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(postedAtEpochMs, actualTransaction.occurredAtEpochMs)
        assertFalse(actualTransaction.isTimeUnknown)
    }

    @Test
    fun earlierDayDateOnlyAlertStaysMidnightAndUnknown(): Unit {
        val postedAtEpochMs: Long = istWallClock(2026, 8, 15, 9, 5)
        val input: TransactionAlertInput = createInput(
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1234 on 14-AUG for UPI/412839-SAMPLE SHOP. Avl Bal: Rs. 23,450.00",
            postedAtEpochMs = postedAtEpochMs
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(istStartOfDay(2026, 8, 14), actualTransaction.occurredAtEpochMs)
        assertTrue(actualTransaction.isTimeUnknown)
    }

    @Test
    fun prepaidOrderMailIsNotACandidate(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "Sample Store",
            text = "Your order #SO-1357 has been placed. Mode of Payment: Prepaid. Total Amount ₹1,234.00. Track your order in the app.",
            sourcePackage = "com.google.android.gm"
        )
        val result: TransactionParseResult = parser.parseResult(input)
        assertFalse(result.isFinancialCandidate)
        assertNull(result.transaction)
    }

    @Test
    fun moneyVerbTouchingAmountStillCounts(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "HDFCBK",
            text = "Rs.450.00debited from A/c XX1234 for UPI/412839-SAMPLE SHOP."
        )
        assertTrue(parser.parseResult(input).isFinancialCandidate)
    }

    @Test
    fun parseAxisUpiDebitUsesYearlessJulyDate(): Unit {
        val postedAtEpochMs: Long = istWallClock(2026, 8, 14, 10, 30)
        val input: TransactionAlertInput = createInput(
            title = "AXISBK",
            text = "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400.",
            postedAtEpochMs = postedAtEpochMs
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(istStartOfDay(2026, 7, 12), actualTransaction.occurredAtEpochMs)
    }

    @Test
    fun parseSbiCreditCardSpentUsesNumericBodyDate(): Unit {
        val postedAtEpochMs: Long = istWallClock(2026, 8, 14, 10, 30)
        val input: TransactionAlertInput = createInput(
            title = "SBICARD",
            text = "Rs.70.00 spent on your SBI Credit Card ending with 6402 at SAMPLEMERCHANTSONAME on 12-07-26 via UPI (Ref No. 600000000103).",
            postedAtEpochMs = postedAtEpochMs
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(istStartOfDay(2026, 7, 12), actualTransaction.occurredAtEpochMs)
    }

    @Test
    fun catchAllDebitKeepsMerchantBeforeRrnAndIsNotForcedToAxis(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "Sample Bank Alerts",
            text = "Rs. 30.00 debited via UPI Transaction Date 19-Nov-26 To SAMPLE TRANSPORT LIMITED RRN 123456789012 Best,"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(3_000L, actualTransaction.amountMinor)
        assertEquals("SAMPLE TRANSPORT LIMITED", actualTransaction.merchantName)
        assertEquals("123456789012", actualTransaction.reference)
        assertNull(actualTransaction.sourceBankCode)
        assertEquals(TransactionChannel.UPI, actualTransaction.channel)
    }

    @Test
    fun catchAllDebitDoesNotReadAtInsideAWord(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "Sample Fund",
            text = "Rs 20,000.00 debited. For any related queries please reach out to SAMPLE FUND"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals("SAMPLE FUND", actualTransaction.merchantName)
        assertNull(actualTransaction.sourceBankCode)
    }

    @Test
    fun hdfcCardDebitStripsGatewayPrefixFromMerchant(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "HDFC Bank InstaAlerts",
            text = "Rs. 1349.00 has been debited from your HDFC Bank Credit Card ending 1234 towards RAZ*sample shop on 01 Nov, 2026 at 15:38:46."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals("HDFC", actualTransaction.sourceBankCode)
        assertEquals("sample shop", actualTransaction.merchantName)
        assertEquals("1234", actualTransaction.instrument.lastDigits)
    }

    @Test
    fun zeroWidthJoinerInsideAmountIsIgnored(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "slice",
            text = "Rs. 11,\u200C000 spent on your credit card 1234 at SAMPLE SHOP on 12 Nov."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(1_100_000L, actualTransaction.amountMinor)
    }

    @Test
    fun smsSenderHeaderOverridesBodyBank(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "VA-SLCBNK-S",
            text = "Rs.250.00 debited via UPI to SAMPLE CAFE on 12-Nov-26."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals("SLICE", actualTransaction.sourceBankCode)
        assertEquals("SAMPLE CAFE", actualTransaction.merchantName)
    }

    @Test
    fun senderDisagreeingWithPatternBankWinsWithLowerConfidence(): Unit {
        val text: String = "Rs.120.00 spent on your Axis Bank Credit Card 1234 at SAMPLE SHOP on 12-Nov-26."
        val agreeing: ParsedTransaction = assertNotNull(parser.parse(createInput(title = "AX-AXISBK-S", text = text)))
        val disagreeing: ParsedTransaction = assertNotNull(parser.parse(createInput(title = "VA-SLCBNK-S", text = text)))
        assertEquals("AXIS", agreeing.sourceBankCode)
        assertEquals("SLICE", disagreeing.sourceBankCode)
        assertTrue(disagreeing.confidence < agreeing.confidence)
    }

    @Test
    fun bankNamedOnPayeeSideIsNotTheSourceBank(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "Alerts",
            text = "Rs. 5,000.00 debited via UPI to AXIS MUTUAL FUND on 12-Nov-26."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertNull(actualTransaction.sourceBankCode)
        assertEquals("AXIS MUTUAL FUND", actualTransaction.merchantName)
    }

    @Test
    fun payeeBankInPaymentAppTitleIsNotTheSender(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "₹500 paid to HDFC Bank Credit Card",
            text = "Paid ₹500 to HDFC Bank Credit Card using UPI."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertNull(actualTransaction.sourceBankCode)
    }

    @Test
    fun documentedSmsHeadersNameTheBankForRulesWithoutOne(): Unit {
        val inputText: String = "Rs.999.00 debited from A/c XX4321 at SAMPLE STORE."
        val expected: Map<String, String> = mapOf(
            "ICICIBK" to "ICICI",
            "SBICARD" to "SBI",
            "SBIBNK" to "SBI",
            "JD-SBIPSG-S" to "SBI",
            "AX-SBIUPI-S" to "SBI",
            "BOBBNK" to "BOB",
            "HDFCBK" to "HDFC",
            "AXISBK" to "AXIS",
            "KOTAKB" to "KOTAK",
            "YESBNK" to "YES",
            "PNBSMS" to "PNB",
            "IDFCFB" to "IDFC",
            "AD-SLCBNK-S" to "SLICE"
        )
        val actual: Map<String, String?> = expected.keys.associateWith { title ->
            parser.parse(createInput(title = title, text = inputText))?.sourceBankCode
        }
        assertEquals(expected, actual)
    }

    @Test
    fun senderHeaderEarnsTheBankBonusOnRulesWithoutOwnBank(): Unit {
        val inputText: String = "Rs.250.00 debited via UPI to SAMPLE CAFE on 12-Nov-26."
        val withHeader: ParsedTransaction = assertNotNull(parser.parse(createInput(title = "AXISBK", text = inputText)))
        val withoutHeader: ParsedTransaction = assertNotNull(parser.parse(createInput(title = "Alerts", text = inputText)))
        assertEquals(withoutHeader.confidence + 0.1, withHeader.confidence, 0.0001)
    }

    @Test
    fun bankSignatureAfterAPhoneNumberOrDashIsNotPayeeSide(): Unit {
        val inputPhone: TransactionAlertInput = createInput(
            title = "Alerts",
            text = "Rs. 40.00 debited via UPI to SAMPLE CAFE on 12-Nov-26. Not you? SMS BLOCK to 919000000000 Axis Bank"
        )
        val inputDash: TransactionAlertInput = createInput(
            title = "Alerts",
            text = "Rs. 40.00 debited via UPI to SAMPLE CAFE on 12-Nov-26. Call 18000000000 to report - Axis Bank"
        )
        assertEquals("AXIS", parser.parse(inputPhone)?.sourceBankCode)
        assertEquals("AXIS", parser.parse(inputDash)?.sourceBankCode)
    }

    @Test
    fun chatTitleFromNonSenderAppDoesNotOverridePatternBank(): Unit {
        val input: TransactionAlertInput = TransactionAlertInput(
            sourceId = "test-key",
            sourcePackage = "com.whatsapp",
            title = "Sample Hdfc Friends",
            text = "Rs.120.00 spent on your Axis Bank Credit Card 1234 at SAMPLE SHOP on 12-Nov-26.",
            postedAtEpochMs = 0L
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals("AXIS", actualTransaction.sourceBankCode)
    }

    @Test
    fun insurerOrFundHouseSenderDoesNotOverrideCardBank(): Unit {
        val inputText: String = "Rs.120.00 spent on your Axis Bank Credit Card 1234 at SAMPLE SHOP on 12-Nov-26."
        val actual: List<String?> = listOf("HDFC Life", "ICICI Prudential Life", "SBI Mutual Fund", "Kotak Securities").map { title ->
            parser.parse(
                TransactionAlertInput("k", "com.google.android.gm", title, inputText, 0L)
            )?.sourceBankCode
        }
        assertEquals(listOf("AXIS", "AXIS", "AXIS", "AXIS"), actual)
    }

    @Test
    fun posMustBeAWholeWord(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "Alerts",
            text = "Rs. 90.00 debited to SAMPLE STORE on 12-Nov-26. Report possible fraud."
        )
        assertEquals(TransactionChannel.UNKNOWN, parser.parse(input)?.channel)
    }

    @Test
    fun contactNamedBobIsNotBankOfBaroda(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "Bob",
            text = "Rs.120.00 spent on your Axis Bank Credit Card 1234 at SAMPLE SHOP on 12-Nov-26."
        )
        assertEquals("AXIS", parser.parse(input)?.sourceBankCode)
    }

    @Test
    fun channelKeywordNeedsAWordStart(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "Alerts",
            text = "Rs. 90.00 debited for purpose SAMPLE to SAMPLE STORE on 12-Nov-26."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals(TransactionChannel.UNKNOWN, actualTransaction.channel)
    }

    @Test
    fun bankCodeNeedsAWordBoundary(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "Alerts",
            text = "Rs. 75.00 debited via UPI to SAMPLEICICIDIRECTSHOP on 12-Nov-26."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertNull(actualTransaction.sourceBankCode)
    }

    @Test
    fun sliceGmailSubjectLineParsesAsSliceCardSpend(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "slice",
            text = "₹60 spent on your credit card"
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals("SLICE", actualTransaction.sourceBankCode)
        assertEquals(6_000L, actualTransaction.amountMinor)
        assertEquals(TransactionType.DEBIT, actualTransaction.type)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, actualTransaction.instrument.type)
        assertNull(actualTransaction.merchantName)
    }

    @Test
    fun hdfcCardMerchantMayContainAsterisk(): Unit {
        val input: TransactionAlertInput = createInput(
            title = "HDFC Bank InstaAlerts",
            text = "Rs. 3018.00 has been debited from your HDFC Bank Credit Card ending 1234 towards ABC*SAMPLESTORE on 02 Nov, 2026 at 10:00:00. SmartEMI: convert to SmartEMI now."
        )
        val actualTransaction: ParsedTransaction = assertNotNull(parser.parse(input))
        assertEquals("ABC*SAMPLESTORE", actualTransaction.merchantName)
    }

    private fun createInput(
        title: String,
        text: String,
        postedAtEpochMs: Long = 0L,
        sourcePackage: String = "com.android.messaging"
    ): TransactionAlertInput {
        return TransactionAlertInput(
            sourceId = "test-key",
            sourcePackage = sourcePackage,
            title = title,
            text = text,
            postedAtEpochMs = postedAtEpochMs
        )
    }

    private fun istWallClock(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        return java.time.ZonedDateTime.of(
            year,
            month,
            day,
            hour,
            minute,
            0,
            0,
            java.time.ZoneId.of("Asia/Kolkata")
        ).toInstant().toEpochMilli()
    }

    private fun istStartOfDay(year: Int, month: Int, day: Int): Long {
        return java.time.LocalDate.of(year, month, day)
            .atStartOfDay(java.time.ZoneId.of("Asia/Kolkata"))
            .toInstant()
            .toEpochMilli()
    }
}
