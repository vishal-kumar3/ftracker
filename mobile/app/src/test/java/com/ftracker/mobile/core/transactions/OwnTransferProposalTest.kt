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
    fun alertNamingOwnAccountNumberProposesIt(): Unit {
        val text: String = "Rs.12000.00 debited from HDFC Bank A/c XX1234 on 31-12-26 to A/c XX4321 via IMPS. " +
            "Ref No 600000000302."
        val parsed: ParsedTransaction = requireNotNull(
            RegexTransactionParser().parse(TransactionAlertInput("t", "com.android.messaging", "HDFCBK", text, 1L))
        )
        assertEquals("XX4321", parsed.counterpartyAccountMask)
        val source: AccountEntity = account("source", "1234")
        val target: AccountEntity = account("target", "4321")
        val facts: TransactionFactEntity = fact(requireNotNull(parsed.counterpartyAccountMask))
        assertEquals("target", OwnTransferProposal.propose(source, facts, null, listOf(source, target)))
    }

    @Test
    fun peerLegNeedsSameNameOtherAccountAndCloseTime(): Unit {
        val debit: TransferLeg = TransferLeg("d", "hdfc", "DEMO USER", 1_000_000L, false)
        val credit: TransferLeg = TransferLeg("c", "icici", "Demo User.", 1_060_000L, false)
        assertEquals(credit, OwnTransferProposal.findPeer(debit, listOf(credit)))
        assertNull(OwnTransferProposal.findPeer(debit, listOf(credit.copy(payeeName = "DEMO SHOP"))))
        assertNull(OwnTransferProposal.findPeer(debit, listOf(credit.copy(accountId = "hdfc"))))
        assertNull(OwnTransferProposal.findPeer(debit, listOf(credit.copy(occurredAtEpochMs = 4_000_000L))))
        assertNull(OwnTransferProposal.findPeer(debit, listOf(credit, credit.copy(transactionId = "c2"))))
        assertNull(OwnTransferProposal.findPeer(debit.copy(payeeName = null), listOf(credit.copy(payeeName = null))))
    }

    @Test
    fun learnedPayeeKeyIsVpaOrNameScopedToPayingAccount(): Unit {
        val named: TransactionFactEntity = fact(null).copy(merchantRaw = "DEMO USER")
        assertEquals(
            IdentifierKey(CounterpartyIdentifiers.OWN_PAYEE, "demo user||hdfc"),
            OwnTransferProposal.payeeKey(named, "hdfc")
        )
        assertEquals(
            IdentifierKey(CounterpartyIdentifiers.VPA, "demouser@okicici"),
            OwnTransferProposal.payeeKey(named.copy(payeeVpa = "demouser@okicici"), "hdfc")
        )
        assertNull(OwnTransferProposal.payeeKey(named, null))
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
    private fun fact(mask: String?): TransactionFactEntity =
        TransactionFactEntity("fact", "alert", null, null, null, mask, null, null, null,
            null, null, null, null, null, null)
}
