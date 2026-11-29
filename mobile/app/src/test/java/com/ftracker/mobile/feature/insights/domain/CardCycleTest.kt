package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.domain.AccountStatementDay
import com.ftracker.mobile.feature.home.domain.HomeLedgerItems
import com.ftracker.mobile.feature.home.domain.PeriodSpend
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Card billing cycles, statement-day resolution, and cycle rows. Synthetic data only. */
class CardCycleTest {
    private fun d(iso: String): LocalDate = LocalDate.parse(iso)

    private fun ms(iso: String): Long = LocalDateTime.parse(iso).atZone(SpendPeriod.IST).toInstant().toEpochMilli()

    private fun account(
        id: String,
        kind: String = "CREDIT_CARD",
        statementDay: Int? = null,
        isApproved: Boolean = true
    ): AccountEntity = AccountEntity(
        id = id, displayName = "AXIS ••••1234", kind = kind, bankCode = "AXIS", lastDigits = "1234",
        currencyCode = "INR", creditLimitMinor = 10_000_000L, rewardBaseBps = null, rewardCategoryJson = null,
        colorHex = null, isArchived = false, isApproved = isApproved, createdAtEpochMs = 1L, updatedAtEpochMs = 1L,
        deletedAtEpochMs = null, statementDay = statementDay
    )

    private fun statement(
        id: String,
        accountId: String,
        statementDate: String?,
        dueDate: String = "2026-04-22T00:00",
        deletedAt: Long? = null
    ): CardStatementEntity = CardStatementEntity(
        id = id, accountId = accountId, sourceAlertId = null, totalDueMinor = 421_000L, minimumDueMinor = null,
        dueDateEpochMs = ms(dueDate), statementDateEpochMs = statementDate?.let { ms(it) }, paidMinor = 0L,
        status = "OPEN", createdAtEpochMs = 1L, updatedAtEpochMs = 1L, deletedAtEpochMs = deletedAt
    )

    private fun debit(id: String, accountId: String, at: String, amountMinor: Long): TransactionEntity =
        TransactionEntity(
            id = id, sourceAlertId = "alert-$id", sourceBankCode = "AXIS", type = "DEBIT",
            amountMinor = amountMinor, currencyCode = "INR", channel = "UPI", instrumentType = "CREDIT_CARD",
            instrumentLastDigits = "1234", merchantName = "QuickMart", reference = null,
            availableBalanceMinor = null, confidence = 1.0, occurredAtEpochMs = ms(at), createdAtEpochMs = ms(at),
            updatedAtEpochMs = ms(at), deletedAtEpochMs = null, isReviewed = true, possibleDuplicateOfId = null,
            categoryId = "groceries", accountId = accountId, transferCounterpartyAccountId = null, tagsJson = null
        )

    @Test
    fun day4CycleRunsFifthToFourth(): Unit {
        val c: SpendPeriod.CardCycle = SpendPeriod.CardCycle.containing(4, d("2026-04-02"))
        assertEquals(d("2026-03-05"), c.startDate)
        assertEquals(d("2026-04-05"), c.endDateExclusive)
        assertEquals(31, c.dayCount)
        assertEquals(SpendPeriod.CardCycle(4, 2026, 4), SpendPeriod.CardCycle.containing(4, d("2026-04-04")))
        assertEquals(SpendPeriod.CardCycle(4, 2026, 5), SpendPeriod.CardCycle.containing(4, d("2026-04-05")))
    }

    @Test
    fun day4CycleAcrossYearEnd(): Unit {
        val c: SpendPeriod.CardCycle = SpendPeriod.CardCycle.containing(4, d("2026-12-20"))
        assertEquals(SpendPeriod.CardCycle(4, 2027, 1), c)
        assertEquals(d("2026-12-05") to d("2027-01-05"), c.startDate to c.endDateExclusive)
        val previous: SpendPeriod = c.previousEquivalent()
        assertEquals(SpendPeriod.CardCycle(4, 2026, 12), previous)
        assertEquals(d("2026-12-05"), previous.endDateExclusive) // last day 2026-12-04
        val lastYear: SpendPeriod = c.samePeriodLastYear()
        assertEquals(SpendPeriod.CardCycle(4, 2026, 1), lastYear)
        assertEquals(d("2025-12-05") to d("2026-01-05"), lastYear.startDate to lastYear.endDateExclusive)
    }

    @Test
    fun day5CycleAcrossFebruaryIs28Days(): Unit {
        val c: SpendPeriod.CardCycle = SpendPeriod.CardCycle(5, 2026, 3)
        assertEquals(d("2026-02-06"), c.startDate)
        assertEquals(d("2026-03-06"), c.endDateExclusive)
        assertEquals(28, c.dayCount)
    }

    @Test
    fun day31ClampsToMonthEnd(): Unit {
        val feb: SpendPeriod.CardCycle = SpendPeriod.CardCycle(31, 2026, 2)
        assertEquals(d("2026-02-01") to d("2026-03-01"), feb.startDate to feb.endDateExclusive)
        val apr: SpendPeriod.CardCycle = SpendPeriod.CardCycle(31, 2026, 4)
        assertEquals(d("2026-04-01") to d("2026-05-01"), apr.startDate to apr.endDateExclusive)
        assertEquals(feb, SpendPeriod.CardCycle(31, 2026, 3).previousEquivalent())
        assertEquals(feb, SpendPeriod.CardCycle.containing(31, d("2026-02-28")))
        assertEquals(SpendPeriod.CardCycle(31, 2026, 3), SpendPeriod.CardCycle.containing(31, d("2026-03-01")))
    }

    @Test
    fun day30HasNoGapOrOverlapAroundFebruary(): Unit {
        val feb: SpendPeriod.CardCycle = SpendPeriod.CardCycle(30, 2026, 2)
        val mar: SpendPeriod.CardCycle = SpendPeriod.CardCycle(30, 2026, 3)
        assertEquals(d("2026-01-31"), feb.startDate)
        assertEquals(feb.endDateExclusive, mar.startDate)
        assertEquals(d("2026-03-31"), mar.endDateExclusive)
    }

    @Test
    fun samePeriodLastYearFromALeapDayClose(): Unit {
        val leap: SpendPeriod.CardCycle = SpendPeriod.CardCycle(29, 2028, 2)
        assertEquals(d("2028-01-30") to d("2028-03-01"), leap.startDate to leap.endDateExclusive)
        val last: SpendPeriod = leap.samePeriodLastYear()
        assertEquals(SpendPeriod.CardCycle(29, 2027, 2), last)
        assertEquals(d("2027-01-30") to d("2027-03-01"), last.startDate to last.endDateExclusive)
    }

    @Test
    fun averageOfThreeUsesThePreviousCyclesNearestFirst(): Unit {
        assertEquals(
            listOf(
                SpendPeriod.CardCycle(4, 2026, 3),
                SpendPeriod.CardCycle(4, 2026, 2),
                SpendPeriod.CardCycle(4, 2026, 1)
            ),
            SpendPeriod.CardCycle(4, 2026, 4).lastNEquivalentPeriods(3)
        )
    }

    @Test
    fun userSetStatementDayWinsThenLatestLiveStatementElseUnknown(): Unit {
        val dated: List<CardStatementEntity> = listOf(statement("s1", "c", "2026-03-09T09:00"))
        assertEquals(4, AccountStatementDay.resolve(account("c", statementDay = 4), dated))
        val learned: List<CardStatementEntity> = listOf(
            statement("s1", "c", "2026-01-12T09:00"),
            statement("s2", "c", "2026-02-15T09:00"),
            statement("s3", "c", "2026-03-20T09:00", deletedAt = 5L),
            statement("s4", "c", null)
        )
        assertEquals(15, AccountStatementDay.resolve(account("c"), learned))
        assertNull(AccountStatementDay.resolve(account("c"), emptyList()))
        assertNull(AccountStatementDay.resolve(account("c", kind = "DEBIT_CARD", statementDay = 4), dated))
    }

    @Test
    fun applyEditKeepsClearsSetsAndValidates(): Unit {
        assertEquals(4, AccountStatementDay.applyEdit(AccountStatementDay.UNCHANGED, 4, "CREDIT_CARD"))
        assertNull(AccountStatementDay.applyEdit(null, 4, "CREDIT_CARD"))
        assertEquals(7, AccountStatementDay.applyEdit(7, 4, "CREDIT_CARD"))
        assertNull(AccountStatementDay.applyEdit(7, 4, "BANK"))
        assertFailsWith<IllegalArgumentException> { AccountStatementDay.applyEdit(32, null, "CREDIT_CARD") }
    }

    @Test
    fun cycleOf31DaysAgainst28ClampsAndShowsPerDay(): Unit {
        val accounts: List<AccountEntity> = listOf(account("acct-c", statementDay = 4), account("acct-y"))
        val rows: List<TransactionEntity> = listOf(
            debit("t1", "acct-c", "2026-03-10T12:00", 31_000L),
            debit("t2", "acct-c", "2026-02-10T12:00", 28_000L),
            debit("t3", "acct-y", "2026-03-10T12:00", 50_000L)
        )
        val cycle: SpendPeriod = SpendPeriod.CardCycle(4, 2026, 4)
        val basis: ComparisonBasis = ComparisonBasis.Single(cycle.previousEquivalent())
        val now: Long = ms("2026-04-04T12:00")
        val r: SpendComparisonResult =
            SpendComparison.compare(rows, accounts, SpendScope.Account("acct-c"), cycle, basis, now)
        assertEquals(31_000L, r.current.netMinor)
        assertEquals(28_000L, r.comparison.netMinor)
        assertEquals(31, r.currentDays)
        assertEquals(28, r.comparisonDays)
        assertTrue(r.isClamped)
        assertTrue(r.showPerDay)
        assertEquals(1_000L, r.currentPerDayMinor)
        assertEquals(1_000L, r.comparisonPerDayMinor)
        val combined: SpendComparisonResult =
            SpendComparison.compare(rows, accounts, SpendScope.Combined, cycle, basis, now)
        assertEquals(81_000L, combined.current.netMinor)
    }

    @Test
    fun reviewedRowInCurrentCycleIsInHeroAndLedgerWhileComparisonStopsToday(): Unit {
        val accounts: List<AccountEntity> = listOf(account("acct-c", statementDay = 4), account("acct-y"))
        val rows: List<TransactionEntity> = listOf(
            debit("t1", "acct-c", "2026-03-10T12:00", 10_000L),
            debit("t2", "acct-c", "2026-03-25T12:00", 5_000L),
            debit("t3", "acct-y", "2026-03-11T12:00", 70_000L)
        )
        val scope: SpendScope = SpendScope.Account("acct-c")
        val choice: SpendChoice = SpendChoice(period = PeriodChoice.ThisCycle, scope = scope)
        val now: Long = ms("2026-03-20T12:00")
        val resolved: ResolvedSpendChoice = choice.resolve(now, 4)
        val cycle: SpendPeriod = resolved.period
        assertEquals(SpendPeriod.CardCycle(4, 2026, 4), cycle)
        assertEquals(15_000L, PeriodSpend.fullPeriodSpendMinor(rows, accounts, cycle, scope))
        val ledger: List<TransactionEntity> = HomeLedgerItems.forPeriod(
            rows.filter { row: TransactionEntity -> scope.includes(row, accounts) },
            "",
            cycle.startEpochMs,
            cycle.endEpochMs
        )
        assertEquals(listOf("t2", "t1"), ledger.map { row: TransactionEntity -> row.id })
        val r: SpendComparisonResult =
            SpendComparison.compare(rows, accounts, scope, cycle, resolved.basis, now)
        assertEquals(10_000L, r.current.netMinor)
    }

    @Test
    fun cycleRowsOnlyForCardsWithAKnownDay(): Unit {
        val accounts: List<AccountEntity> = listOf(
            account("acct-c", statementDay = 4),
            account("acct-x"),
            account("acct-b", kind = "BANK", statementDay = 4)
        )
        val statements: List<CardStatementEntity> = listOf(
            statement("old", "acct-c", null, dueDate = "2026-02-22T00:00"),
            statement("new", "acct-c", null, dueDate = "2026-03-22T00:00")
        )
        val rows: List<TransactionEntity> = listOf(
            debit("t1", "acct-c", "2026-03-10T12:00", 12_000L),
            debit("t2", "acct-x", "2026-03-10T12:00", 99_000L)
        )
        val strip: List<CardCycleRow> = CardCycles.rows(accounts, statements, rows, ms("2026-04-02T12:00"))
        assertEquals(listOf("acct-c"), strip.map { row: CardCycleRow -> row.account.id })
        assertEquals(12_000L, strip.single().spendMinor)
        assertEquals(3, strip.single().daysLeft)
        assertEquals("new", strip.single().lastStatement?.id)
        assertEquals(
            listOf("acct-x"),
            CardCycles.withoutStatementDay(accounts, statements).map { a: AccountEntity -> a.id }
        )
    }
}
