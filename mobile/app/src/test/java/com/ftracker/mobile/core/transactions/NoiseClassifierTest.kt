package com.ftracker.mobile.core.transactions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoiseClassifierTest {
    private val parser: RegexTransactionParser = RegexTransactionParser()

    @Test
    fun classifiedChatNoiseIsCapturableButUnknownNotificationIsNot(): Unit {
        val chatInput: TransactionAlertInput = createInput(
            sourcePackage = "com.whatsapp",
            title = "Riya",
            text = "Are we still meeting at 6 for dinner?"
        )
        val chatResult: TransactionParseResult = parser.parseResult(chatInput)
        assertEquals(NoiseReason.DENYLISTED_APP, chatResult.noiseReason)
        assertTrue(chatResult.isCapturable)
        val unknownResult: TransactionParseResult = parser.parseResult(
            createInput(title = "Alerts", text = "The meeting starts at 4 pm.")
        )
        assertNull(unknownResult.noiseReason)
        assertFalse(unknownResult.isCapturable)
    }

    @Test
    fun promoWithPaymentWordsIsNoiseUnlessTrustedBankSenderOrMaskIsPresent(): Unit {
        val promoInput: TransactionAlertInput = createInput(
            sourcePackage = "com.android.shell",
            title = "GPay",
            text = "Paid ₹120 to SAMPLE SHOP. Get ₹500 voucher."
        )
        val promoResult: TransactionParseResult = parser.parseResult(promoInput)
        assertEquals(NoiseReason.PROMO, promoResult.noiseReason)
        assertFalse(promoResult.isFinancialCandidate)
        val senderInput: TransactionAlertInput = createInput(
            title = "HDFCBK",
            text = "Get ₹500 voucher and Rs.500 was debited from your account."
        )
        val senderResult: TransactionParseResult = parser.parseResult(senderInput)
        assertNull(senderResult.noiseReason)
        assertTrue(senderResult.isFinancialCandidate)
        val maskedInput: TransactionAlertInput = createInput(
            sourcePackage = "com.android.shell",
            title = "Alerts",
            text = "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET. Get ₹500 voucher."
        )
        val maskedResult: TransactionParseResult = parser.parseResult(maskedInput)
        assertNull(maskedResult.noiseReason)
        assertTrue(maskedResult.isFinancialCandidate)
    }

    @Test
    fun dltPromotionalHeaderAlwaysVetoesAndOtherTrustedPromosRespectPaymentEvidence(): Unit {
        val promoText: String = "Pre-approved Personal Loan up to Rs.5,00,000! Get Rs.2,000 cashback offer. Apply now!"
        val dltPromo: TransactionParseResult = parser.parseResult(
            createInput(
                title = "VK-HDFCBK-P",
                text = promoText
            )
        )
        assertEquals(NoiseReason.PROMO, dltPromo.noiseReason)
        assertFalse(dltPromo.isFinancialCandidate)
        val dltPromoWithMask: TransactionParseResult = parser.parseResult(
            createInput(
                title = "VK-HDFCBK-P",
                text = "Rs.450.00 debited from A/c XX1234. $promoText"
            )
        )
        assertEquals(NoiseReason.PROMO, dltPromoWithMask.noiseReason)
        val regularPromo: TransactionParseResult = parser.parseResult(
            createInput(
                title = "VK-HDFCBK-S",
                text = "Pre-approved loan offer. Apply now for Rs.5,00,000."
            )
        )
        assertEquals(NoiseReason.PROMO, regularPromo.noiseReason)
        val realDebitWithPromoFooter: TransactionParseResult = parser.parseResult(
            createInput(
                title = "VK-HDFCBK-S",
                text = "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET. Get Rs.2,000 cashback offer. Apply now!"
            )
        )
        assertNotNull(realDebitWithPromoFooter.transaction)
        assertNull(realDebitWithPromoFooter.noiseReason)
        assertEquals("HDFCBK", SenderRegistry.normalizeHeader("VK-HDFCBK-S"))
        assertEquals("HDFCBK", SenderRegistry.normalizeHeader("VK-HDFCBK-T"))
        assertEquals("HDFCBK", SenderRegistry.normalizeHeader("VK-HDFCBK-P"))
    }

    @Test
    fun unsupportedMoneySignalsStayNarrowForOtpPromosAndChatApps(): Unit {
        val otp: TransactionParseResult = parser.parseResult(
            createInput(
                title = "AD-HDFCBK-S",
                text = "Your OTP for payment USD 14.99 is 482913."
            )
        )
        assertEquals(NoiseReason.OTP, otp.noiseReason)
        assertFalse(otp.isFinancialCandidate)
        val promo: TransactionParseResult = parser.parseResult(
            createInput(
                title = "AD-HDFCBK-S",
                text = "Special cashback offer for your USD 14.99 payment. Apply now!"
            )
        )
        assertEquals(NoiseReason.PROMO, promo.noiseReason)
        assertFalse(promo.isFinancialCandidate)
        val chat: TransactionParseResult = parser.parseResult(
            createInput(
                sourcePackage = "com.whatsapp",
                title = "Riya",
                text = "Payment USD 14.99 for dinner tonight?"
            )
        )
        assertFalse(chat.isFinancialCandidate)
    }

    @Test
    fun otpIsLabeledOnlyWhenNoTransactionSignalIsPresent(): Unit {
        val otpResult: TransactionParseResult = parser.parseResult(
            createInput(
                title = "One-time password",
                text = "482913 is your OTP for login. Do not share it with anyone."
            )
        )
        assertEquals(NoiseReason.OTP, otpResult.noiseReason)
        assertTrue(otpResult.isCapturable)
        val debitResult: TransactionParseResult = parser.parseResult(
            createInput(
                title = "HDFCBK",
                text = "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET. Do not share OTP 482913."
            )
        )
        assertNotNull(debitResult.transaction)
        assertNull(debitResult.noiseReason)
        assertTrue(debitResult.isCapturable)
    }

    @Test
    fun emiConversionPromoIsNoiseEvenWhenIgnoreIfPaid(): Unit {
        val result: TransactionParseResult = parser.parseResult(
            createInput(
                title = "HDFCBK",
                text = "HDFC Bank Credit Card xx1234 Service Update: Bill of Rs. 3,018 as on 12-Nov-26 " +
                    "is eligible for conversion to EMI of Rs. 280 p.m. Ignore if paid."
            )
        )
        assertEquals(NoiseReason.PROMO, result.noiseReason)
        assertNull(result.transaction)
        assertNull(result.statement)
        assertFalse(result.isFinancialCandidate)
    }

    @Test
    fun paymentReminderAndOrderConfirmationAreNoise(): Unit {
        val reminder: TransactionParseResult = parser.parseResult(
            createInput(
                sourcePackage = "com.google.android.gm",
                title = "Amazon Pay",
                text = "Payment Reminder. Your mobile postpaid bill payment is due on 12 Nov 2026. Amount ₹706.82. Pay Now."
            )
        )
        assertEquals(NoiseReason.PROMO, reminder.noiseReason)
        assertFalse(reminder.isFinancialCandidate)
        val order: TransactionParseResult = parser.parseResult(
            createInput(
                sourcePackage = "com.google.android.gm",
                title = "Sample Shop",
                text = "Your order is confirmed (#12345). Order #12345 has been confirmed. Total ₹799.00."
            )
        )
        assertEquals(NoiseReason.PROMO, order.noiseReason)
        assertNull(order.transaction)
        val rewards: TransactionParseResult = parser.parseResult(
            createInput(
                sourcePackage = "com.google.android.gm",
                title = "SBI Rewardz",
                text = "E-statement: You have 120 Points worth Rs.30 as on 12 October 2026."
            )
        )
        assertEquals(NoiseReason.PROMO, rewards.noiseReason)
        val walletCredit: TransactionParseResult = parser.parseResult(
            createInput(
                sourcePackage = "com.whatsapp",
                title = "Sample Mart",
                text = "Rs.200.00 has been credited to your Sample Mart account."
            )
        )
        assertEquals(NoiseReason.DENYLISTED_APP, walletCredit.noiseReason)
    }

    @Test
    fun denylistedAppDoesNotOverrideTrustedBankSender(): Unit {
        val input: TransactionAlertInput = createInput(
            sourcePackage = "com.whatsapp",
            title = "HDFCBK",
            text = "Your account alert does not contain a transaction."
        )
        assertNull(parser.parseResult(input).noiseReason)
    }

    private fun createInput(
        title: String,
        text: String,
        sourcePackage: String = "com.android.messaging"
    ): TransactionAlertInput {
        return TransactionAlertInput(
            sourceId = "noise-test",
            sourcePackage = sourcePackage,
            title = title,
            text = text,
            postedAtEpochMs = 1_700_000_000_000L
        )
    }
}
