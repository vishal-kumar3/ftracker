package com.ftracker.mobile.feature.home.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.insights.domain.SpendScope
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PeriodSpendTest {
    @Test
    fun sumsDebitsInMonthAndPrefersBudgetComparison(): Unit {
        val nowEpochMs: Long = 1_784_000_000_000L // mid July 2026 UTC-ish
        val inMonth: TransactionEntity = txn(
            id = "a",
            amountMinor = 10_000_00L,
            occurredAtEpochMs = nowEpochMs - 86_400_000L
        )
        val outOfMonth: TransactionEntity = txn(
            id = "b",
            amountMinor = 50_000_00L,
            occurredAtEpochMs = nowEpochMs - 40L * 86_400_000L
        )
        val credit: TransactionEntity = txn(
            id = "c",
            amountMinor = 2_000_00L,
            type = "CREDIT",
            occurredAtEpochMs = nowEpochMs
        )
        val summary: PeriodSpendSummary = PeriodSpend.forCurrentMonth(
            transactions = listOf(inMonth, outOfMonth, credit),
            accounts = emptyList(),
            statements = emptyList(),
            budgetTotalMinor = 20_000_00L,
            nowEpochMs = nowEpochMs,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(10_000_00L, summary.spendMinor)
        assertEquals(20_000_00L, summary.comparisonMinor)
        assertEquals(PeriodSpendComparison.BUDGET, summary.comparison)
        assertEquals(10_000_00L, summary.remainingMinor)
    }

    @Test
    fun netsRefundCreditsButIgnoresOrdinaryMoneyIn(): Unit {
        val nowEpochMs: Long = 1_784_000_000_000L
        val debit: TransactionEntity = txn(
            id = "d1",
            amountMinor = 10_000_00L,
            occurredAtEpochMs = nowEpochMs
        )
        val refund: TransactionEntity = txn(
            id = "r1",
            amountMinor = 2_000_00L,
            type = "CREDIT",
            occurredAtEpochMs = nowEpochMs,
            tagsJson = """["refund"]"""
        )
        val income: TransactionEntity = txn(
            id = "i1",
            amountMinor = 50_000_00L,
            type = "CREDIT",
            occurredAtEpochMs = nowEpochMs
        )
        val summary: PeriodSpendSummary = PeriodSpend.forCurrentMonth(
            transactions = listOf(debit, refund, income),
            accounts = emptyList(),
            statements = emptyList(),
            budgetTotalMinor = 0L,
            nowEpochMs = nowEpochMs,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(8_000_00L, summary.spendMinor)
    }

    @Test
    fun netsCashbackCreditsAndIgnoresBillPaymentDebits(): Unit {
        val nowEpochMs: Long = 1_784_000_000_000L
        val debit: TransactionEntity = txn(
            id = "d1",
            amountMinor = 10_000_00L,
            occurredAtEpochMs = nowEpochMs
        )
        val cashback: TransactionEntity = txn(
            id = "cb1",
            amountMinor = 50_00L,
            type = "CREDIT",
            occurredAtEpochMs = nowEpochMs,
            tagsJson = """["cashback"]"""
        )
        val billPay: TransactionEntity = txn(
            id = "bp1",
            amountMinor = 3_000_00L,
            occurredAtEpochMs = nowEpochMs,
            tagsJson = """["bill_payment"]"""
        )
        val summary: PeriodSpendSummary = PeriodSpend.forCurrentMonth(
            transactions = listOf(debit, cashback, billPay),
            accounts = emptyList(),
            statements = emptyList(),
            budgetTotalMinor = 0L,
            nowEpochMs = nowEpochMs,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(9_950_00L, summary.spendMinor)
    }

    @Test
    fun fallsBackToAvailableWhenNoBudget(): Unit {
        val nowEpochMs: Long = 1_784_000_000_000L
        val account: AccountEntity = AccountEntity(
            id = "acc-1",
            displayName = "HDFC",
            kind = "CREDIT_CARD",
            bankCode = "HDFC",
            lastDigits = "1234",
            currencyCode = "INR",
            creditLimitMinor = 100_000_00L,
            rewardBaseBps = null,
            rewardCategoryJson = null,
            colorHex = null,
            isArchived = false,
            isApproved = true,
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L,
            deletedAtEpochMs = null
        )
        val summary: PeriodSpendSummary = PeriodSpend.forCurrentMonth(
            transactions = listOf(
                txn(
                    id = "d",
                    amountMinor = 5_000_00L,
                    occurredAtEpochMs = nowEpochMs,
                    availableBalanceMinor = 80_000_00L
                )
            ),
            accounts = listOf(account),
            statements = emptyList(),
            budgetTotalMinor = 0L,
            nowEpochMs = nowEpochMs,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(5_000_00L, summary.spendMinor)
        assertEquals(80_000_00L, summary.comparisonMinor)
        assertEquals(PeriodSpendComparison.AVAILABLE, summary.comparison)
    }

    @Test
    fun ignoresUnreviewedAndFlaggedDuplicates(): Unit {
        val nowEpochMs: Long = 1_784_000_000_000L
        val approved: TransactionEntity = txn(
            id = "ok",
            amountMinor = 450_00L,
            occurredAtEpochMs = nowEpochMs
        )
        val pending: TransactionEntity = txn(
            id = "pend",
            amountMinor = 2_541_00L,
            occurredAtEpochMs = nowEpochMs,
            isReviewed = false
        )
        val flaggedDup: TransactionEntity = txn(
            id = "dup",
            amountMinor = 450_00L,
            occurredAtEpochMs = nowEpochMs,
            possibleDuplicateOfId = "ok"
        )
        val summary: PeriodSpendSummary = PeriodSpend.forCurrentMonth(
            transactions = listOf(approved, pending, flaggedDup),
            accounts = emptyList(),
            statements = emptyList(),
            budgetTotalMinor = 0L,
            nowEpochMs = nowEpochMs,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(450_00L, summary.spendMinor)
    }

    private fun txn(
        id: String,
        amountMinor: Long,
        type: String = "DEBIT",
        occurredAtEpochMs: Long,
        availableBalanceMinor: Long? = null,
        tagsJson: String? = null,
        isReviewed: Boolean = true,
        possibleDuplicateOfId: String? = null,
        accountId: String = "acc-1"
    ): TransactionEntity {
        return TransactionEntity(
            id = id,
            sourceAlertId = "alert-$id",
            sourceBankCode = "HDFC",
            type = type,
            amountMinor = amountMinor,
            currencyCode = "INR",
            channel = "UPI",
            instrumentType = "CREDIT_CARD",
            instrumentLastDigits = "1234",
            merchantName = "M",
            reference = null,
            availableBalanceMinor = availableBalanceMinor,
            confidence = 1.0,
            occurredAtEpochMs = occurredAtEpochMs,
            createdAtEpochMs = occurredAtEpochMs,
            updatedAtEpochMs = occurredAtEpochMs,
            deletedAtEpochMs = null,
            isReviewed = isReviewed,
            possibleDuplicateOfId = possibleDuplicateOfId,
            categoryId = null,
            accountId = accountId,
            transferCounterpartyAccountId = null,
            tagsJson = tagsJson
        )
    }

    @Test
    fun defaultZoneIsIstAtMonthEdges(): Unit {
        val late: TransactionEntity = txn(id = "late", amountMinor = 100_00L, occurredAtEpochMs = ist(2026, 7, 31, 23, 30))
        val early: TransactionEntity = txn(id = "early", amountMinor = 200_00L, occurredAtEpochMs = ist(2026, 8, 1, 0, 30))
        fun spend(now: Long): Long = PeriodSpend.forCurrentMonth(
            transactions = listOf(late, early),
            accounts = emptyList(),
            statements = emptyList(),
            budgetTotalMinor = 0L,
            nowEpochMs = now
        ).spendMinor
        assertEquals(100_00L, spend(ist(2026, 7, 15, 12, 0)))
        assertEquals(200_00L, spend(ist(2026, 8, 15, 12, 0)))
    }

    @Test
    fun forPeriodProratesCapForNonMonthAndLeavesCalendarMonthWhole(): Unit {
        val rolling: SpendPeriod = SpendPeriod.RollingWindow(15, java.time.LocalDate.of(2026, 11, 16))
        val prorated: PeriodSpendSummary = PeriodSpend.forPeriod(
            emptyList(), emptyList(), emptyList(), 100_00L, 300_00L, rolling, "Last 15 days"
        )
        assertEquals(150_00L, prorated.comparisonMinor)
        assertEquals(50_00L, prorated.remainingMinor)
        assertEquals(15, prorated.proratedDays)
        val month: PeriodSpendSummary = PeriodSpend.forPeriod(
            emptyList(), emptyList(), emptyList(), 100_00L, 300_00L, SpendPeriod.CalendarMonth(2026, 11), "November"
        )
        assertEquals(300_00L, month.comparisonMinor)
        assertEquals(null, month.proratedDays)
    }

    private fun account(
        id: String,
        kind: String = "CREDIT_CARD",
        creditLimitMinor: Long? = 100_000_00L
    ): AccountEntity = AccountEntity(
        id = id, displayName = "AXIS ••••1234", kind = kind, bankCode = "AXIS", lastDigits = "1234",
        currencyCode = "INR", creditLimitMinor = creditLimitMinor, rewardBaseBps = null, rewardCategoryJson = null,
        colorHex = null, isArchived = false, isApproved = true, createdAtEpochMs = 1L, updatedAtEpochMs = 1L,
        deletedAtEpochMs = null
    )

    private fun twoCardRows(nowEpochMs: Long): List<TransactionEntity> = listOf(
        txn(id = "d1", amountMinor = 5_000_00L, occurredAtEpochMs = nowEpochMs, availableBalanceMinor = 80_000_00L),
        txn(
            id = "d2", amountMinor = 1_000_00L, occurredAtEpochMs = nowEpochMs,
            availableBalanceMinor = 30_000_00L, accountId = "acc-2"
        )
    )

    @Test
    fun accountScopeUsesOnlyThatCardsAvailableNeverTheCombinedBudget(): Unit {
        val card: AccountEntity = account(id = "acc-1")
        val rows: List<TransactionEntity> = twoCardRows(1_784_000_000_000L)
        val cycle: SpendPeriod = SpendPeriod.CardCycle(4, 2026, 8)
        fun scoped(budgetMinor: Long): PeriodSpendSummary = PeriodSpend.forPeriod(
            rows, listOf(card, account(id = "acc-2")), emptyList(), 5_000_00L, budgetMinor, cycle, "cycle",
            SpendScope.Account("acc-1"), card
        )
        val withBudget: PeriodSpendSummary = scoped(300_00L)
        assertEquals(PeriodSpendComparison.AVAILABLE, withBudget.comparison)
        assertEquals(80_000_00L, withBudget.comparisonMinor)
        assertNull(withBudget.remainingMinor)
        assertNull(withBudget.proratedDays)
        assertEquals(withBudget, scoped(0L))
    }

    @Test
    fun accountScopeOnABankAccountHasNoComparison(): Unit {
        val bank: AccountEntity = account(id = "acc-b", kind = "BANK", creditLimitMinor = null)
        val actual: PeriodSpendSummary = PeriodSpend.forPeriod(
            emptyList(), listOf(bank), emptyList(), 100_00L, 300_00L, SpendPeriod.CalendarMonth(2026, 11),
            "November", SpendScope.Account("acc-b"), bank
        )
        assertEquals(PeriodSpendComparison.NONE, actual.comparison)
        assertNull(actual.comparisonMinor)
        assertNull(actual.remainingMinor)
    }

    @Test
    fun combinedScopeIsUnchanged(): Unit {
        val rows: List<TransactionEntity> = twoCardRows(1_784_000_000_000L)
        val accounts: List<AccountEntity> = listOf(account(id = "acc-1"), account(id = "acc-2"))
        val month: SpendPeriod = SpendPeriod.CalendarMonth(2026, 7)
        val budget: PeriodSpendSummary =
            PeriodSpend.forPeriod(rows, accounts, emptyList(), 6_000_00L, 300_00L, month, "July")
        assertEquals(PeriodSpendComparison.BUDGET, budget.comparison)
        assertEquals(300_00L, budget.comparisonMinor)
        val available: PeriodSpendSummary =
            PeriodSpend.forPeriod(rows, accounts, emptyList(), 6_000_00L, 0L, month, "July")
        assertEquals(PeriodSpendComparison.AVAILABLE, available.comparison)
        assertEquals(110_000_00L, available.comparisonMinor)
    }

    @Test
    fun selectedScopeHasNoBudgetOrAvailableComparison(): Unit {
        val rows: List<TransactionEntity> = twoCardRows(1_784_000_000_000L)
        val accounts: List<AccountEntity> = listOf(account(id = "acc-1"), account(id = "acc-2"))
        val month: SpendPeriod = SpendPeriod.CalendarMonth(2026, 7)
        val selected: PeriodSpendSummary = PeriodSpend.forPeriod(
            rows, accounts, emptyList(), 6_000_00L, 300_00L, month, "July",
            SpendScope.Selected(listOf("acc-1", "acc-2"))
        )
        assertEquals(PeriodSpendComparison.NONE, selected.comparison)
        assertNull(selected.comparisonMinor)
        assertNull(selected.remainingMinor)
        assertNull(selected.proratedDays)
        val noBudget: PeriodSpendSummary = PeriodSpend.forPeriod(
            rows, accounts, emptyList(), 6_000_00L, 0L, month, "July",
            SpendScope.Selected(listOf("acc-1", "acc-2"))
        )
        assertEquals(PeriodSpendComparison.NONE, noBudget.comparison)
        assertNull(noBudget.comparisonMinor)
    }

    private fun ist(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        LocalDate.of(y, m, d).atTime(h, min).atZone(SpendPeriod.IST).toInstant().toEpochMilli()
}
