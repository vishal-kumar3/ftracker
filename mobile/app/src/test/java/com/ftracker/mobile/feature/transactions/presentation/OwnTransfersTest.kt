package com.ftracker.mobile.feature.transactions.presentation

import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OwnTransfersTest {
    @Test
    fun unreviewedDebitWithDestinationIsAProposedTransfer(): Unit {
        val inputProposal: TransactionInboxItem = item(counterpartyAccountId = "savings")

        assertTrue(OwnTransfers.isProposal(inputProposal))
        assertTrue(OwnTransfers.isTransfer(inputProposal))
    }

    @Test
    fun ordinaryDebitWithoutDestinationIsNotATransfer(): Unit {
        val inputDebit: TransactionInboxItem = item(counterpartyAccountId = null)

        assertFalse(OwnTransfers.isTransfer(inputDebit))
    }

    @Test
    fun transferUpdateFilesProposalAsTransferKeepingDestinationAndDropsOtherKinds(): Unit {
        val inputProposal: TransactionInboxItem = item(counterpartyAccountId = "savings", tags = listOf("one_off"))

        val actualUpdate = OwnTransfers.transferUpdate(inputProposal, categoryId = null)

        assertEquals(TransactionType.TRANSFER, actualUpdate?.type)
        assertEquals("savings", actualUpdate?.transferCounterpartyAccountId)
        assertEquals(listOf("own_transfer"), actualUpdate?.tags)
    }

    private fun item(
        counterpartyAccountId: String?,
        tags: List<String> = emptyList()
    ): TransactionInboxItem {
        return TransactionInboxItem(
            alertId = "a",
            transactionId = "t",
            sourcePackage = "bank.app",
            title = "Sample",
            text = "body",
            postedAtEpochMs = 0L,
            sourceBankCode = "AXIS",
            type = TransactionType.DEBIT,
            amountMinor = 34900L,
            currencyCode = "INR",
            channel = TransactionChannel.UPI,
            instrumentLastDigits = "1234",
            merchantName = "Sample Cafe",
            reference = "REF",
            confidence = 1.0,
            isReviewed = false,
            isPossibleDuplicate = false,
            hasParsedTransaction = true,
            transferCounterpartyAccountId = counterpartyAccountId,
            tags = tags
        )
    }
}
