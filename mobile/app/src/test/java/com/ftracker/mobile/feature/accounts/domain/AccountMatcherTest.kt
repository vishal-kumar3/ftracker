package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.core.transactions.PaymentInstrumentType
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.AccountIdentifierEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AccountMatcherTest {
    @Test
    fun issuerAliasHitsWhenLiveAndMissesWhenDeleted(): Unit {
        val account: AccountEntity = createCard("card", "HDFC", "2468")
        val live: AccountIdentifierEntity = AccountIdentifierEntity.issuerAlias(
            "card", "HDFC", "2468", AccountIdentifierEntity.SOURCE_USER, 1L
        )
        assertEquals(
            "card",
            AccountMatcher.findByAlias(listOf(account), listOf(live), "HDFC", "2468")?.id
        )
        assertNull(
            AccountMatcher.findByAlias(
                listOf(account),
                listOf(live.copy(deletedAtEpochMs = 2L)),
                "HDFC",
                "2468"
            )
        )
    }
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
        val vague = AccountMatcher.findVagueCard(listOf(credit), emptyList(), "1234")
        assertEquals(credit.id, vague?.id)
        assertEquals("CREDIT_CARD", vague?.kind)
    }

    @Test
    fun resolveOrCreateNeverTurnsBankIntoCreditCard(): Unit {
        assertNull(AccountMatcher.findVagueCard(emptyList(), emptyList(), "1234"))
        assertFailsWith<IllegalArgumentException> {
            AccountMatcher.resolveOrCreate(
                existing = emptyList(),
                bankCode = "HDFC",
                instrumentType = PaymentInstrumentType.CARD,
                lastDigits = "1234",
                nowEpochMs = 1L
            )
        }
        val bank = AccountMatcher.resolveOrCreate(
            existing = emptyList(),
            bankCode = "HDFC",
            instrumentType = PaymentInstrumentType.ACCOUNT,
            lastDigits = "1234",
            nowEpochMs = 1L
        ).account
        val credit = AccountMatcher.resolveOrCreate(
            existing = listOf(bank),
            bankCode = "HDFC",
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            lastDigits = "1234",
            nowEpochMs = 2L
        )
        assertTrue(credit.isNew)
        assertEquals("BANK", bank.kind)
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
        val vague = AccountMatcher.findVagueCard(listOf(debit), emptyList(), "1234")
        assertEquals(debit.id, vague?.id)
        assertEquals("DEBIT_CARD", vague?.kind)
    }

    @Test
    fun resolveOrCreateUpgradesBankKindWhenDebitArrives(): Unit {
        val vague = AccountMatcher.resolveOrCreate(
            existing = emptyList(),
            bankCode = "HDFC",
            instrumentType = PaymentInstrumentType.ACCOUNT,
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
    fun vagueCardMatchesThreeDigitSuffix(): Unit {
        val credit = createCard("credit", "HDFC", "1357")
        assertEquals(credit.id, AccountMatcher.findVagueCard(listOf(credit), emptyList(), "357")?.id)
    }

    @Test
    fun vagueCardWithTwoMatchesIsAmbiguous(): Unit {
        val debit = createCard("debit", "HDFC", "1357").copy(kind = "DEBIT_CARD")
        val credit = createCard("credit", "HDFC", "1357").copy(kind = "CREDIT_CARD")
        assertNull(AccountMatcher.findVagueCard(listOf(debit, credit), emptyList(), "1357"))
    }

    @Test
    fun vagueCardMatchesAccountAcrossBanks(): Unit {
        val card = createCard("card", "HDFC", "1357")
        assertEquals(card.id, AccountMatcher.findVagueCard(listOf(card), emptyList(), "1357")?.id)
        assertEquals(card.id, AccountMatcher.findVagueCard(listOf(card), emptyList(), "357")?.id)
    }

    @Test
    fun findByAliasRequiresExactBankAndDigits(): Unit {
        val card = createCard("card", "HDFC", "1357")
        val alias = AccountIdentifierEntity.issuerAlias(card.id, "SLICE", "1357", AccountIdentifierEntity.SOURCE_MERGE, 1L)
        assertEquals(card.id, AccountMatcher.findByAlias(listOf(card), listOf(alias), "SLICE", "1357")?.id)
        assertNull(AccountMatcher.findByAlias(listOf(card), listOf(alias), "HDFC", "1357"))
    }

    @Test
    fun mergedTombstoneRoutesVagueCardToTarget(): Unit {
        val target = createCard("target", "HDFC", "1357").copy(isApproved = true)
        val tombstone = createCard("source", "SLICE", "1357").copy(
            mergedIntoAccountId = target.id,
            deletedAtEpochMs = 5L
        )
        val alias = AccountIdentifierEntity.issuerAlias(target.id, "SLICE", "1357", AccountIdentifierEntity.SOURCE_MERGE, 5L)
        assertEquals(target.id, AccountMatcher.findVagueCard(listOf(target, tombstone), listOf(alias), "1357")?.id)
    }

    @Test
    fun archivedOnlyVagueCardMatchIsNull(): Unit {
        val archived = createCard("archived", "HDFC", "1357").copy(isArchived = true)
        assertNull(AccountMatcher.findVagueCard(listOf(archived), emptyList(), "1357"))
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
