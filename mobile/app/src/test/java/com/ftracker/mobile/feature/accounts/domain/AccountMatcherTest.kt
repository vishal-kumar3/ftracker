package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.core.transactions.PaymentInstrumentType
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountMatcherTest {
    @Test
    fun suffixRequiresOneCompatibleCardAndExactIdentityWins(): Unit {
        val one = createCard("one", "SBI", "1234")
        val two = createCard("two", "SBI", "5234")
        fun resolve(rows: List<AccountEntity>, digits: String) =
            AccountMatcher.resolveOrCreate(rows, "SBI", PaymentInstrumentType.CREDIT_CARD, digits, 2L)
        assertEquals(one.id, resolve(listOf(one), "234").account.id)
        assertTrue(AccountMatcher.ambiguousSuffix(listOf(one, two), "SBI", PaymentInstrumentType.CREDIT_CARD, "234"))
        assertEquals(one.id, resolve(listOf(one, two), "1234").account.id)
        val upgraded = resolve(listOf(one.copy(lastDigits = "234")), "1234")
        assertEquals(one.id, upgraded.account.id)
        assertEquals("1234", upgraded.account.lastDigits)
        assertTrue(upgraded.shouldPersist)
    }

    @Test
    fun digitlessBankAndMergedIssuerNeedOneLiveIdentity(): Unit {
        val bank = createCard("b", "SBI", "1234").copy(kind = "BANK")
        val target = createCard("card", "HDFC", "1234").copy(isApproved = true)
        val alias = createCard("alias", "SBI", "1234").copy(mergedIntoAccountId = target.id, deletedAtEpochMs = 5)
        val rows = listOf(bank, target, alias)
        assertEquals(bank, AccountMatcher.findSingleAccount(rows, "SBI", PaymentInstrumentType.ACCOUNT))
        assertNull(AccountMatcher.findSingleAccount(rows, "SBI", PaymentInstrumentType.UNKNOWN))
        assertEquals(target, AccountMatcher.findSingleCreditCard(rows, "SBI"))
        assertEquals(target, AccountMatcher.resolveOrCreate(rows, "SBI", PaymentInstrumentType.CREDIT_CARD, "1234", 6).account)
    }
    @Test
    fun findSingleCreditCardNeedsExactlyOneActiveIssuerCard(): Unit {
        val inputCard = createCard(id = "c1", bankCode = "SLICE", lastDigits = "1234")
        val inputBank = createCard(id = "b1", bankCode = "SLICE", lastDigits = "9999").copy(kind = "BANK")
        val inputOther = createCard(id = "c2", bankCode = "HDFC", lastDigits = "5678")
        val inputDeleted = createCard(id = "c3", bankCode = "SLICE", lastDigits = "4321").copy(deletedAtEpochMs = 5L)
        val actualOne = AccountMatcher.findSingleCreditCard(listOf(inputCard, inputBank, inputOther, inputDeleted), "SLICE")
        assertEquals("c1", actualOne?.id)
        val inputSecond = createCard(id = "c4", bankCode = "SLICE", lastDigits = "8765")
        assertNull(AccountMatcher.findSingleCreditCard(listOf(inputCard, inputSecond), "SLICE"))
        assertNull(AccountMatcher.findSingleCreditCard(listOf(inputOther), "SLICE"))
        assertNull(AccountMatcher.findSingleCreditCard(listOf(inputCard), null))
    }

    private fun createCard(id: String, bankCode: String, lastDigits: String): AccountEntity {
        return AccountMatcher.resolveOrCreate(
            existing = emptyList(),
            bankCode = bankCode,
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            lastDigits = lastDigits,
            nowEpochMs = 1L
        ).account.copy(id = id)
    }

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
    fun resolveOrCreateNeverTurnsBankIntoCreditCard(): Unit {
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
        assertTrue(credit.isNew)
        assertEquals("BANK", vague.kind)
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
