package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.core.transactions.PaymentInstrumentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccountMatcherTest {
    @Test
    fun resolveOrCreateReusesSameBankDigitsAndKind(): Unit {
        val first = AccountMatcher.resolveOrCreate(
            existing = emptyList(),
            bankCode = "HDFC",
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            lastDigits = "1234",
            nowEpochMs = 1L
        )
        assertTrue(first.second)
        val second = AccountMatcher.resolveOrCreate(
            existing = listOf(first.first),
            bankCode = "HDFC",
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            lastDigits = "1234",
            nowEpochMs = 2L
        )
        assertFalse(second.second)
        assertEquals(first.first.id, second.first.id)
    }

    @Test
    fun resolveOrCreateCreatesForDifferentDigits(): Unit {
        val first = AccountMatcher.resolveOrCreate(
            existing = emptyList(),
            bankCode = "HDFC",
            instrumentType = PaymentInstrumentType.DEBIT_CARD,
            lastDigits = "1234",
            nowEpochMs = 1L
        ).first
        val second = AccountMatcher.resolveOrCreate(
            existing = listOf(first),
            bankCode = "HDFC",
            instrumentType = PaymentInstrumentType.DEBIT_CARD,
            lastDigits = "5678",
            nowEpochMs = 2L
        )
        assertTrue(second.second)
        assertTrue(first.id != second.first.id)
    }
}
