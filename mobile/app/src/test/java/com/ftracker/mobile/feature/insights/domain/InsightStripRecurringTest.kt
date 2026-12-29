package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetRow
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InsightStripRecurringTest {
    private val monthly: Triple<Int, Int, Int> = Triple(30, 25, 35)
    private val weekly: Triple<Int, Int, Int> = Triple(7, 5, 9)

    private fun days(vararg iso: String): List<LocalDate> = iso.map { LocalDate.parse(it) }

    @Test
    fun anOldIrregularHistoryNoLongerBlocksARecentRun(): Unit {
        val d = days("2032-01-02", "2032-01-20", "2032-03-05", "2032-04-05", "2032-05-05")
        assertEquals(listOf(2, 3, 4), InsightStrip.recurringRun(d, monthly))
    }

    @Test
    fun oneMissedMonthIsAllowedButNotTwoIrregularities(): Unit {
        assertEquals(listOf(0, 1, 2), InsightStrip.recurringRun(days("2032-01-05", "2032-02-05", "2032-04-05"), monthly))
        assertNull(InsightStrip.recurringRun(days("2032-01-05", "2032-03-05", "2032-03-20", "2032-05-05"), monthly))
    }

    @Test
    fun anExtraPurchaseInsideOrAfterTheRunIsSkipped(): Unit {
        assertEquals(
            listOf(0, 2, 3),
            InsightStrip.recurringRun(days("2032-01-05", "2032-01-18", "2032-02-05", "2032-03-05"), monthly)
        )
        assertEquals(
            listOf(0, 1, 2),
            InsightStrip.recurringRun(days("2032-01-05", "2032-02-05", "2032-03-05", "2032-03-12"), monthly)
        )
    }

    @Test
    fun frequentShopsAreNotWeekly(): Unit {
        assertNull(InsightStrip.recurringRun(days("2032-01-01", "2032-01-04", "2032-01-07", "2032-01-10"), weekly))
    }

    @Test
    fun selectedSetKeepsBudgetPaceOffAndFiltersCardDue(): Unit {
        val now: Long = LocalDate.of(2031, 5, 15).atTime(12, 0).atZone(SpendPeriod.IST).toInstant().toEpochMilli()
        val period: SpendPeriod = SpendPeriod.CalendarMonth(2031, 5)
        val accounts: List<AccountEntity> = listOf(card("acct-b"), card("acct-c"), card("acct-e", isArchived = true))
        val rows: List<TransactionEntity> = listOf(
            txn("s1", 90_000L, LocalDate.of(2031, 5, 5), "acct-b", "shopping"),
            txn("s2", 10_000L, LocalDate.of(2031, 4, 5), "acct-b", "shopping")
        )
        val statements: List<CardStatementEntity> = listOf(
            statement("due-b", "acct-b", now + 3L * 86_400_000L, 500_000L, 100_000L),
            statement("due-c", "acct-c", now - 86_400_000L, 200_000L, 0L),
            statement("due-e", "acct-e", now - 86_400_000L, 260_000L, 0L)
        )
        val budgets: List<CategoryBudgetRow> = listOf(CategoryBudgetRow("shopping", 100_000L, 1L))
        fun pick(scope: SpendScope): List<Insight> {
            val result: SpendComparisonResult = SpendComparison.compare(
                rows, accounts, scope, period, ComparisonBasis.Single(period.previousEquivalent()), now
            )
            val bridge: SpendBridge = SpendBridge.compute(
                rows, accounts, scope, period.startEpochMs, period.endEpochMs
            )
            return InsightStrip.pick(
                rows, accounts, scope, period, result, bridge, now, budgets = budgets, statements = statements
            )
        }
        val combined: List<Insight> = pick(SpendScope.Combined)
        assertTrue(combined.any { insight: Insight -> insight.kind == InsightKind.BUDGET_PACE })
        assertEquals("acct-c", combined.first { insight: Insight -> insight.kind == InsightKind.CARD_DUE }.subjectId)
        val bothCards: List<Insight> = pick(SpendScope.Selected(listOf("acct-b", "acct-c")))
        assertFalse(bothCards.any { insight: Insight -> insight.kind == InsightKind.BUDGET_PACE })
        val bothDue: Insight = bothCards.first { insight: Insight -> insight.kind == InsightKind.CARD_DUE }
        assertEquals("acct-c", bothDue.subjectId)
        assertEquals(2, bothDue.count)
        val oneLiveCard: List<Insight> = pick(SpendScope.Selected(listOf("acct-b", "acct-e")))
        assertFalse(oneLiveCard.any { insight: Insight -> insight.kind == InsightKind.BUDGET_PACE })
        val filteredDue: Insight = oneLiveCard.first { insight: Insight -> insight.kind == InsightKind.CARD_DUE }
        assertEquals("acct-b", filteredDue.subjectId)
        assertEquals(1, filteredDue.count)
        val oneAccount: List<Insight> = pick(SpendScope.Account("acct-b"))
        assertFalse(oneAccount.any { insight: Insight -> insight.kind == InsightKind.BUDGET_PACE })
        assertEquals("acct-b", oneAccount.first { insight: Insight -> insight.kind == InsightKind.CARD_DUE }.subjectId)
    }

    private fun card(id: String, isArchived: Boolean = false): AccountEntity = AccountEntity(
        id = id, displayName = "HDFC ••••1234", kind = "CREDIT_CARD", bankCode = "HDFC", lastDigits = "1234",
        currencyCode = "INR", creditLimitMinor = 10_000_000L, rewardBaseBps = null, rewardCategoryJson = null,
        colorHex = null, isArchived = isArchived, isApproved = true, createdAtEpochMs = 1L, updatedAtEpochMs = 1L,
        deletedAtEpochMs = null
    )

    private fun statement(
        id: String,
        accountId: String,
        dueDateEpochMs: Long,
        totalDueMinor: Long,
        paidMinor: Long
    ): CardStatementEntity = CardStatementEntity(
        id = id, accountId = accountId, sourceAlertId = null, totalDueMinor = totalDueMinor, minimumDueMinor = null,
        dueDateEpochMs = dueDateEpochMs, statementDateEpochMs = dueDateEpochMs - 20L * 86_400_000L, paidMinor = paidMinor,
        status = "OPEN", createdAtEpochMs = 1L, updatedAtEpochMs = 1L, deletedAtEpochMs = null
    )

    private fun txn(
        id: String,
        amountMinor: Long,
        day: LocalDate,
        accountId: String,
        categoryId: String
    ): TransactionEntity {
        val at: Long = day.atTime(12, 0).atZone(SpendPeriod.IST).toInstant().toEpochMilli()
        return TransactionEntity(
            id = id, sourceAlertId = "alert-$id", sourceBankCode = "HDFC", type = "DEBIT", amountMinor = amountMinor,
            currencyCode = "INR", channel = "UPI", instrumentType = "CREDIT_CARD", instrumentLastDigits = "1234",
            merchantName = "SAMPLE SHOP", reference = null, availableBalanceMinor = null, confidence = 1.0,
            occurredAtEpochMs = at, createdAtEpochMs = at, updatedAtEpochMs = at, deletedAtEpochMs = null,
            isReviewed = true, possibleDuplicateOfId = null, categoryId = categoryId, accountId = accountId,
            transferCounterpartyAccountId = null
        )
    }
}
