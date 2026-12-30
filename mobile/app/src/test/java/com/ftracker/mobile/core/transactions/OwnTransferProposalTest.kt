package com.ftracker.mobile.core.transactions

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionFactEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OwnTransferProposalTest {
    @Test
    fun secondMaskFindsUniqueOwnAccountAndAmbiguousMaskReturnsNull(): Unit {
        val source: AccountEntity = account("source", "2468")
        val target: AccountEntity = account("target", "468")
        val fact: TransactionFactEntity = fact("XX468")
        assertEquals("target", OwnTransferProposal.propose(source, fact, null, listOf(source, target)))
        assertNull(OwnTransferProposal.propose(source, fact, null, listOf(source, target, account("target-2", "468"))))
    }

    @Test
    fun ownAccountCounterpartyProposesItsAccount(): Unit {
        val source: AccountEntity = account("source", "2468")
        val target: AccountEntity = account("target", "468")
        val counterparty: CounterpartyEntity = CounterpartyEntity(
            "cp", "OWN_ACCOUNT", "HDFC ••468", null, "target",
            1L, 1L, null
        )
        assertEquals("target", OwnTransferProposal.propose(source, null, counterparty, listOf(source, target)))
    }

    @Test
    fun accountMarkedNotMineIsNeverProposed(): Unit {
        val source: AccountEntity = account("source", "2468")
        val target: AccountEntity = account("target", "468").copy(isOwnAccount = false)
        assertNull(OwnTransferProposal.propose(source, fact("XX468"), null, listOf(source, target)))
    }

    private fun account(id: String, digits: String): AccountEntity =
        AccountEntity(id, "Account", "BANK", "HDFC", digits, "INR", null, null, null, null,
            false, true, 1L, 1L, null)
    private fun fact(mask: String): TransactionFactEntity =
        TransactionFactEntity("fact", "alert", null, null, null, mask, null, null, null,
            null, null, null, null, null, null)
}
