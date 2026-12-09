package com.ftracker.mobile.core.transactions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Synthetic fixtures only (privacy-fixtures): shapes of Gmail / app alerts that gave no parse
// or a junk merchant before fix/grok-email-alerts-card-scroll.
class EmailAlertParsingTest {
    private val parser: RegexTransactionParser = RegexTransactionParser()

    @Test
    fun sbiNeftCreditEmailParsesSenderAndDate(): Unit {
        val tx: ParsedTransaction = assertNotNull(
            parser.parse(
                gmail(
                    title = "neftinfo.itps",
                    text = "NEFT Transaction Dear Customer, Thank you for banking with State Bank of India. " +
                        "Your account has been credited for NEFT received as per the details given below " +
                        "Credited to Your A/c: XX1234 Amount: INR 10,000.00 UTR No.: ABCDH00000000001 " +
                        "Date: 01/12/2026 Sent by: ACME PRIVATE LIMITED Sender Bank IFSC: ABCD0000001"
                )
            )
        )
        assertEquals(TransactionType.CREDIT, tx.type)
        assertEquals(1_000_000L, tx.amountMinor)
        assertEquals(TransactionChannel.NEFT, tx.channel)
        assertEquals("SBI", tx.sourceBankCode)
        assertEquals("1234", tx.instrument.lastDigits)
        assertEquals("ACME PRIVATE LIMITED", tx.merchantName)
        assertEquals("ABCDH00000000001", tx.reference)
        assertEquals(istStartOfDay(2026, 12, 1), tx.occurredAtEpochMs)
    }

    @Test
    fun autopayEmailMerchantStopsBeforeBoilerplate(): Unit {
        val tx: ParsedTransaction = assertNotNull(
            parser.parse(
                gmail(
                    title = "Axis Bank Alerts",
                    text = "Payment successful Dear Customer, INR 20,000.00 has been debited from your A/c no. XX1234 " +
                        "via UPI AutoPay Mandate ID SAMPLEMANDATE001 For related queries please reach out to " +
                        "SAMPLE MUTUAL FUND Please report this payment if you find it to be suspicious or " +
                        "fraudulent Report Payment Powered By"
                )
            )
        )
        assertEquals(TransactionType.DEBIT, tx.type)
        assertEquals(2_000_000L, tx.amountMinor)
        assertEquals("1234", tx.instrument.lastDigits)
        val merchant: String? = tx.merchantName
        assertTrue(merchant == null || merchant == "SAMPLE MUTUAL FUND", "merchant was '$merchant'")
    }

    @Test
    fun merchantNeverKeepsReportBoilerplate(): Unit {
        val tx: ParsedTransaction = assertNotNull(
            parser.parse(
                gmail(
                    title = "Axis Bank Alerts",
                    text = "INR 500.00 debited from A/c no. XX1234 to SAMPLE MUTUAL FUND Please report this payment " +
                        "if you find it to be suspicious or fraudulent Report Payment Powered By"
                )
            )
        )
        assertEquals("SAMPLE MUTUAL FUND", tx.merchantName)
    }

    @Test
    fun sliceEmailSubjectPlusBodyKeepsPayee(): Unit {
        val tx: ParsedTransaction = assertNotNull(
            parser.parse(
                gmail(
                    title = "slice",
                    text = "₹60 spent on your credit card\nHi there, you made a UPI payment of ₹60 to SAMPLE CAFE " +
                        "using your slice credit card xx4321 on 08 Dec 2026."
                )
            )
        )
        assertEquals("SLICE", tx.sourceBankCode)
        assertEquals(6_000L, tx.amountMinor)
        assertEquals(TransactionType.DEBIT, tx.type)
        assertEquals("4321", tx.instrument.lastDigits)
        assertEquals("SAMPLE CAFE", tx.merchantName)
    }

    @Test
    fun slicePaidToViaUpiParsesPayee(): Unit {
        val tx: ParsedTransaction = assertNotNull(
            parser.parse(
                gmail(title = "slice", text = "₹60 paid to SAMPLE CAFE via UPI using your slice credit card")
            )
        )
        assertEquals("SLICE", tx.sourceBankCode)
        assertEquals("SAMPLE CAFE", tx.merchantName)
        assertEquals(TransactionChannel.UPI, tx.channel)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, tx.instrument.type)
    }

    @Test
    fun sliceAppPaymentToVpaKeepsHandle(): Unit {
        val tx: ParsedTransaction = assertNotNull(
            parser.parse(
                app(
                    pkg = "indwin.c3.shareapp",
                    title = "slice",
                    text = "Payment of ₹60 to samplecafe@okaxis successful using your slice credit card"
                )
            )
        )
        assertEquals("SLICE", tx.sourceBankCode)
        assertEquals(TransactionType.DEBIT, tx.type)
        assertEquals("samplecafe@okaxis", tx.merchantName)
    }

    @Test
    fun sliceSpentAtMerchantOnSlice(): Unit {
        val tx: ParsedTransaction = assertNotNull(
            parser.parse(gmail(title = "slice", text = "You've spent ₹60 at SAMPLE CAFE on slice"))
        )
        assertEquals("SLICE", tx.sourceBankCode)
        assertEquals("SAMPLE CAFE", tx.merchantName)
    }

    @Test
    fun hdfcCardSmsWithIsoTimestamp(): Unit {
        val tx: ParsedTransaction = assertNotNull(
            parser.parse(
                sms(
                    title = "AD-HDFCBK-S",
                    text = "Spent Rs.285 On HDFC Bank Card 1234 At PTM*SAMPLE STORE On 2026-12-08:23:12:59." +
                        "Not You? To Block+Reissue Call 18000000000/SMS BLOCK CC 1234 to 7000000000"
                )
            )
        )
        assertEquals(TransactionType.DEBIT, tx.type)
        assertEquals(28_500L, tx.amountMinor)
        assertEquals("HDFC", tx.sourceBankCode)
        assertEquals("1234", tx.instrument.lastDigits)
        assertEquals(PaymentInstrumentType.CREDIT_CARD, tx.instrument.type)
        assertEquals("SAMPLE STORE", tx.merchantName)
        assertEquals(istWallClock(2026, 12, 8, 23, 12, 59), tx.occurredAtEpochMs)
        assertEquals(false, tx.isTimeUnknown)
    }

    @Test
    fun naviReceivedDepositedInBankAccount(): Unit {
        val tx: ParsedTransaction = assertNotNull(
            parser.parse(
                app(
                    pkg = "com.naviapp",
                    title = "Navi",
                    text = "Received ₹16 from NAVI LIMITED Deposited in your State Bank of India account."
                )
            )
        )
        assertEquals(TransactionType.CREDIT, tx.type)
        assertEquals(1_600L, tx.amountMinor)
        assertEquals("NAVI LIMITED", tx.merchantName)
        assertEquals("SBI", tx.sourceBankCode)
        assertNull(tx.instrument.lastDigits)
    }

    @Test
    fun promoAndOrderEmailsStayUnparsed(): Unit {
        val samples: List<Pair<String, String>> = listOf(
            "SAMPLESTORE" to "Flat 50% off on your next order above Rs.999. Shop the sale now!",
            "Amazon.in" to "Your order of 1 item has been cancelled. Order total ₹1,299",
            "Groww" to "Your SIP of ₹1,000 in Sample Fund is due tomorrow. Keep ₹1,000 ready in your bank account",
            "Sample Card Rewards" to "Your reward points statement: you earned 120 points on spends worth Rs.5,000 this month",
            "Sample Shop" to "Your order has been shipped. Amount payable on delivery ₹499"
        )
        for ((title, text) in samples) {
            assertNull(parser.parse(gmail(title = title, text = text)), "should not parse: $text")
        }
    }

    private fun gmail(title: String, text: String): TransactionAlertInput =
        app(pkg = "com.google.android.gm", title = title, text = text)

    private fun sms(title: String, text: String): TransactionAlertInput =
        app(pkg = "com.google.android.apps.messaging", title = title, text = text)

    private fun app(pkg: String, title: String, text: String): TransactionAlertInput =
        TransactionAlertInput(
            sourceId = "test-key",
            sourcePackage = pkg,
            title = title,
            text = text,
            postedAtEpochMs = istWallClock(2026, 12, 9, 9, 0, 0)
        )

    private fun istWallClock(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int): Long =
        java.time.ZonedDateTime.of(year, month, day, hour, minute, second, 0, java.time.ZoneId.of("Asia/Kolkata"))
            .toInstant().toEpochMilli()

    private fun istStartOfDay(year: Int, month: Int, day: Int): Long =
        java.time.LocalDate.of(year, month, day).atStartOfDay(java.time.ZoneId.of("Asia/Kolkata"))
            .toInstant().toEpochMilli()
}
