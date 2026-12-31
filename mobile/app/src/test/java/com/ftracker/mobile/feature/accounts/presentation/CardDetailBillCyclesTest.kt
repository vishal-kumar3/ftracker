package com.ftracker.mobile.feature.accounts.presentation

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CardDetailBillCyclesTest {
    @Test
    fun incomingTransferIsMovedInAndNotMoneyIn(): Unit {
        val incoming: TransactionEntity = bankRow(
            id = "move-in",
            type = "TRANSFER",
            amountMinor = 2_000_000L,
            accountId = "salary",
            transferCounterpartyAccountId = "savings"
        )
        val actual: CardDetailBankSummary = CardDetailBankSummaryCalculator.calculate(
            monthRows = emptyList(),
            incomingTransfers = listOf(incoming),
            accountIdsByKind = emptyMap()
        )
        assertEquals(0L, actual.moneyInMinor)
        assertEquals(2_000_000L, actual.movedInMinor)
    }

    @Test
    fun transferWithNoDestinationStillCountsAsMovedOut(): Unit {
        val outgoing: TransactionEntity = bankRow(id = "move-out", type = "TRANSFER", amountMinor = 1_500_000L)
        val actual: CardDetailBankSummary = CardDetailBankSummaryCalculator.calculate(
            monthRows = listOf(outgoing),
            incomingTransfers = emptyList(),
            accountIdsByKind = emptyMap()
        )
        assertEquals(1_500_000L, actual.movedOutMinor)
    }

    @Test
    fun billPaymentDebitAndCardTransferCountOnceAfterDuplicateFiltering(): Unit {
        val billDebit: TransactionEntity = bankRow(
            id = "bill-debit",
            type = "DEBIT",
            amountMinor = 99_900L,
            tags = listOf("bill_payment")
        )
        val duplicateTransfer: TransactionEntity = bankRow(
            id = "duplicate-transfer",
            type = "TRANSFER",
            amountMinor = 99_900L,
            transferCounterpartyAccountId = "card",
            possibleDuplicateOfId = billDebit.id
        )
        val separateCardTransfer: TransactionEntity = bankRow(
            id = "card-transfer",
            type = "TRANSFER",
            amountMinor = 50_000L,
            transferCounterpartyAccountId = "card"
        )
        val actual: CardDetailBankSummary = CardDetailBankSummaryCalculator.calculate(
            monthRows = listOf(billDebit, duplicateTransfer, separateCardTransfer),
            incomingTransfers = emptyList(),
            accountIdsByKind = mapOf("card" to "CREDIT_CARD")
        )
        assertEquals(149_900L, actual.cardBillsPaidMinor)
    }

    @Test
    fun noStatementsUsesCurrentCycleAndIncludesClosingDay() {
        val inputAccount: AccountEntity = AccountEntity(
            id = "fake-card",
            displayName = "Sample card",
            kind = "CREDIT_CARD",
            bankCode = "SAMPLE",
            lastDigits = "1234",
            currencyCode = "INR",
            creditLimitMinor = 100_000L,
            rewardBaseBps = null,
            rewardCategoryJson = null,
            colorHex = null,
            isArchived = false,
            isApproved = true,
            createdAtEpochMs = 0L,
            updatedAtEpochMs = 0L,
            deletedAtEpochMs = null,
            statementDay = 31
        )
        val inputNowEpochMs: Long = LocalDate.of(2026, 12, 31)
            .atTime(12, 0)
            .atZone(SpendPeriod.IST)
            .toInstant()
            .toEpochMilli()
        val actualOptions: List<CardDetailBillOption> = CardDetailBillCycles.options(
            account = inputAccount,
            statements = emptyList(),
            nowEpochMs = inputNowEpochMs
        )
        val actualPeriod: SpendPeriod = actualOptions.single().period
        val closingDayRowEpochMs: Long = LocalDate.of(2026, 12, 31)
            .atTime(20, 0)
            .atZone(SpendPeriod.IST)
            .toInstant()
            .toEpochMilli()
        val nextDayRowEpochMs: Long = LocalDate.of(2027, 1, 1)
            .atStartOfDay(SpendPeriod.IST)
            .toInstant()
            .toEpochMilli()
        assertEquals(LocalDate.of(2026, 12, 1), actualPeriod.startDate)
        assertEquals(LocalDate.of(2027, 1, 1), actualPeriod.endDateExclusive)
        assertTrue(closingDayRowEpochMs >= actualPeriod.startEpochMs)
        assertTrue(closingDayRowEpochMs < actualPeriod.endEpochMs)
        assertTrue(nextDayRowEpochMs >= actualPeriod.endEpochMs)
    }

    private fun bankRow(
        id: String,
        type: String,
        amountMinor: Long,
        accountId: String? = "salary",
        transferCounterpartyAccountId: String? = null,
        tags: List<String> = emptyList(),
        possibleDuplicateOfId: String? = null
    ): TransactionEntity = TransactionEntity(
        id = id,
        sourceAlertId = "alert-$id",
        sourceBankCode = "SAMPLE",
        type = type,
        amountMinor = amountMinor,
        currencyCode = "INR",
        channel = "UPI",
        instrumentType = "BANK",
        instrumentLastDigits = "1234",
        merchantName = null,
        reference = null,
        availableBalanceMinor = null,
        confidence = 1.0,
        occurredAtEpochMs = 1L,
        createdAtEpochMs = 1L,
        updatedAtEpochMs = 1L,
        deletedAtEpochMs = null,
        isReviewed = true,
        possibleDuplicateOfId = possibleDuplicateOfId,
        categoryId = null,
        accountId = accountId,
        transferCounterpartyAccountId = transferCounterpartyAccountId,
        tagsJson = TransactionTags.encode(tags)
    )
}
