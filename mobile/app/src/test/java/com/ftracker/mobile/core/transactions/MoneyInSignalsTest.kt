package com.ftracker.mobile.core.transactions

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MoneyInSignalsTest {
    @Test
    fun detectsRefundAndReversalVerbs(): Unit {
        assertTrue(MoneyInSignals.isRefundText("Rs.100 refunded to card XX1234 from AMAZON"))
        assertTrue(MoneyInSignals.isRefundText("INR 50 transaction reversed on UPI"))
        assertTrue(MoneyInSignals.isRefundText("Amount credited as refund to A/c XX9999"))
    }

    @Test
    fun ignoresOrdinaryCreditsAndBlockedPhrases(): Unit {
        assertFalse(MoneyInSignals.isRefundText("INR 2000 credited to A/c XX9876 from EMPLOYER"))
        assertFalse(MoneyInSignals.isRefundText("Get cashback offer and refund later"))
        assertFalse(MoneyInSignals.isRefundText("Items are non-refundable once opened"))
    }
}
