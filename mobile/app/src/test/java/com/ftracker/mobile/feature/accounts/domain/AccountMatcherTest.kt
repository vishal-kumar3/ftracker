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
        assertTrue(first.isNew)
        assertFalse(first.account.isApproved)
        val second = AccountMatcher.resolveOrCreate(
            existing = listOf(first.account),
            bankCode = "HDFC",
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            lastDigits = "1234",
            nowEpochMs = 2L
        )
        assertFalse(second.isNew)
        assertFalse(second.shouldPersist)
        assertEquals(first.account.id, second.account.id)
    }

    @Test
    fun resolveOrCreateCreatesForDifferentDigits(): Unit {
        val first = AccountMatcher.resolveOrCreate(
            existing = emptyList(),
            bankCode = "SBI",
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            lastDigits = "1111",
            nowEpochMs = 1L
        ).account
        val second = AccountMatcher.resolveOrCreate(
            existing = listOf(first),
            bankCode = "SBI",
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            lastDigits = "2222",
            nowEpochMs = 2L
        )
        assertTrue(second.isNew)
        assertTrue(first.id != second.account.id)
    }

    @Test
    fun resolveOrCreateReusesAcrossProvidersWhenKindDriftsToBank(): Unit {
        val credit = AccountMatcher.resolveOrCreate(
            existing = emptyList(),
            bankCode = "HDFC",
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            lastDigits = "1234",
            nowEpochMs = 1L
        ).account
        // ponytail: CARD/UNKNOWN → BANK mimics second SMS provider wording
        val vague = AccountMatcher.resolveOrCreate(
            existing = listOf(credit),
            bankCode = "HDFC",
            instrumentType = PaymentInstrumentType.CARD,
            lastDigits = "1234",
            nowEpochMs = 2L
        )
        assertFalse(vague.isNew)
        assertEquals(credit.id, vague.account.id)
        assertEquals("CREDIT_CARD", vague.account.kind)
    }

    @Test
    fun resolveOrCreateUpgradesBankKindWhenCreditArrives(): Unit {
        val vague = AccountMatcher.resolveOrCreate(
            existing = emptyList(),
            bankCode = "HDFC",
            instrumentType = PaymentInstrumentType.CARD,
            lastDigits = "1234",
            nowEpochMs = 1L
        ).account
        assertEquals("BANK", vague.kind)
        val credit = AccountMatcher.resolveOrCreate(
            existing = listOf(vague),
            bankCode = "HDFC",
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            lastDigits = "1234",
            nowEpochMs = 2L
        )
        assertFalse(credit.isNew)
        assertTrue(credit.shouldPersist)
        assertEquals(vague.id, credit.account.id)
        assertEquals("CREDIT_CARD", credit.account.kind)
    }

    @Test
    fun resolveOrCreateKeepsCreditAndDebitSeparate(): Unit {
        val credit = AccountMatcher.resolveOrCreate(
            existing = emptyList(),
            bankCode = "HDFC",
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            lastDigits = "1234",
            nowEpochMs = 1L
        ).account
        val debit = AccountMatcher.resolveOrCreate(
            existing = listOf(credit),
            bankCode = "HDFC",
            instrumentType = PaymentInstrumentType.DEBIT_CARD,
            lastDigits = "1234",
            nowEpochMs = 2L
        )
        assertTrue(debit.isNew)
        assertTrue(credit.id != debit.account.id)
    }

    @Test
    fun resolveOrCreateReusesDebitAcrossProvidersWhenKindDriftsToBank(): Unit {
        val debit = AccountMatcher.resolveOrCreate(
            existing = emptyList(),
            bankCode = "HDFC",
            instrumentType = PaymentInstrumentType.DEBIT_CARD,
            lastDigits = "1234",
            nowEpochMs = 1L
        ).account
        val vague = AccountMatcher.resolveOrCreate(
            existing = listOf(debit),
            bankCode = "HDFC",
            instrumentType = PaymentInstrumentType.CARD,
            lastDigits = "1234",
            nowEpochMs = 2L
        )
        assertFalse(vague.isNew)
        assertEquals(debit.id, vague.account.id)
        assertEquals("DEBIT_CARD", vague.account.kind)
    }

    @Test
    fun resolveOrCreateUpgradesBankKindWhenDebitArrives(): Unit {
        val vague = AccountMatcher.resolveOrCreate(
            existing = emptyList(),
            bankCode = "HDFC",
            instrumentType = PaymentInstrumentType.CARD,
            lastDigits = "1234",
            nowEpochMs = 1L
        ).account
        assertEquals("BANK", vague.kind)
        val debit = AccountMatcher.resolveOrCreate(
            existing = listOf(vague),
            bankCode = "HDFC",
            instrumentType = PaymentInstrumentType.DEBIT_CARD,
            lastDigits = "1234",
            nowEpochMs = 2L
        )
        assertFalse(debit.isNew)
        assertTrue(debit.shouldPersist)
        assertEquals(vague.id, debit.account.id)
        assertEquals("DEBIT_CARD", debit.account.kind)
    }

    @Test
    fun defaultDisplayNameOmitsKindWhenDigitsMissing(): Unit {
        val actual: String = AccountMatcher.defaultDisplayName(
            bankCode = "AXIS",
            kind = "BANK",
            lastDigits = null
        )
        assertEquals("AXIS", actual)
        assertEquals(
            "HDFC ••••1234",
            AccountMatcher.defaultDisplayName("HDFC", "CREDIT_CARD", "1234")
        )
    }
}
