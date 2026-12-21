package com.ftracker.mobile.core.transactions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MoneyInSignalsTest {
    @Test
    fun detectsRefundAndReversalVerbs(): Unit {
        assertTrue(MoneyInSignals.isRefundText("Rs.100 refunded to card XX1234 from AMAZON"))
        assertTrue(MoneyInSignals.isRefundText("INR 50 transaction reversed on UPI"))
        assertTrue(MoneyInSignals.isRefundText("Amount credited as refund to A/c XX9999"))
        assertEquals(
            CaptureKind.REFUND,
            MoneyInSignals.classify("Rs.499.00 has been refunded to your credit card XX1234 from AMAZON")
        )
    }

    @Test
    fun ignoresOrdinaryCreditsAndBlockedPhrases(): Unit {
        assertFalse(MoneyInSignals.isRefundText("INR 2000 credited to A/c XX9876 from EMPLOYER"))
        assertFalse(MoneyInSignals.isRefundText("Get cashback offer and refund later"))
        assertFalse(MoneyInSignals.isRefundText("Items are non-refundable once opened"))
        assertEquals(
            CaptureKind.OTHER,
            MoneyInSignals.classify("Get cashback offer and refund later")
        )
    }

    @Test
    fun classifiesCashbackButNotCashbackOffer(): Unit {
        assertEquals(
            CaptureKind.CASHBACK,
            MoneyInSignals.classify("Rs.50.00 cashback has been credited to your credit card XX1234")
        )
        assertEquals(
            CaptureKind.OTHER,
            MoneyInSignals.classify("Earn Rs.50 cashback offer on your next spend")
        )
    }

    @Test
    fun classifiesRepaymentAndPaymentReceived(): Unit {
        assertEquals(
            CaptureKind.REPAYMENT,
            MoneyInSignals.classify(
                "Repayment of Rs.1,567 received for the slice credit card. The amount has been credited to your card account - slice"
            )
        )
        assertEquals(
            CaptureKind.BILL_PAYMENT,
            MoneyInSignals.classify(
                "DEAR HDFCBANK CARDMEMBER, PAYMENT OF Rs. 5000.00 RECEIVED TOWARDS YOUR CREDIT CARD ENDING WITH 0518"
            )
        )
    }

    @Test
    fun upiSpendUsingCardIsNotBillPayment(): Unit {
        assertEquals(
            CaptureKind.OTHER,
            MoneyInSignals.classify("slice Hi there, you made a UPI payment of ₹60 to SAMPLE CAFE using your slice credit card xx1357")
        )
        assertEquals(
            CaptureKind.BILL_PAYMENT,
            MoneyInSignals.classify("Your payment of Rs.500 on your credit card ending 1234 is successful")
        )
    }

    @Test
    fun classifiesBillPaymentAndLeavesUtilitySiAsOther(): Unit {
        assertEquals(
            CaptureKind.BILL_PAYMENT,
            MoneyInSignals.classify("Rs.8000 bill payment towards your credit card XX1234")
        )
        assertEquals(
            CaptureKind.OTHER,
            MoneyInSignals.classify(
                "Rs. 1.00 has been debited from your account towards JioHotstar. Please check SI history for further details."
            )
        )
    }

    @Test
    fun accountlessCashbackAndRepaymentWaitInInbox(): Unit {
        assertFalse(MoneyInSignals.shouldAutoApprove(CaptureKind.CASHBACK, hasAccount = false))
        assertFalse(MoneyInSignals.shouldAutoApprove(CaptureKind.REPAYMENT, hasAccount = false))
        assertTrue(MoneyInSignals.shouldAutoApprove(CaptureKind.CASHBACK, hasAccount = true))
        assertTrue(MoneyInSignals.shouldAutoApprove(CaptureKind.REPAYMENT, hasAccount = true))
        assertTrue(MoneyInSignals.shouldAutoApprove(CaptureKind.REFUND, hasAccount = false))
        assertTrue(MoneyInSignals.shouldAutoApprove(CaptureKind.BILL_PAYMENT, hasAccount = false))
        assertFalse(MoneyInSignals.shouldAutoApprove(CaptureKind.OTHER, hasAccount = true))
    }

    @Test
    fun lowConfidenceNeverAutoApprovesMoneyIn(): Unit {
        assertFalse(
            MoneyInSignals.shouldAutoApprove(CaptureKind.REFUND, hasAccount = true, confidence = 0.60)
        )
        assertFalse(
            MoneyInSignals.shouldAutoApprove(CaptureKind.CASHBACK, hasAccount = true, confidence = 0.60)
        )
        assertFalse(
            MoneyInSignals.shouldAutoApprove(CaptureKind.REPAYMENT, hasAccount = true, confidence = 0.60)
        )
        assertFalse(
            MoneyInSignals.shouldAutoApprove(CaptureKind.BILL_PAYMENT, hasAccount = true, confidence = 0.60)
        )
        assertTrue(
            MoneyInSignals.shouldAutoApprove(CaptureKind.REFUND, hasAccount = false, confidence = 0.70)
        )
    }
}
