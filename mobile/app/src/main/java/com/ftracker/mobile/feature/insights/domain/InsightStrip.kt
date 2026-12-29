package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.domain.DueGroupId
import com.ftracker.mobile.feature.accounts.domain.DueTimeline
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetRow
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class InsightKind { CHANGE, ONE_OFF, BUDGET_PACE, CARD_DUE, NEW_HABIT, RECURRING }

/**
 * One line of the Home insight strip. Amounts are positive paise. [rowIds] are the transactions behind it.
 * CHANGE: [amountMinor] is the signed change, [causeMinor] the top merchant's share of it. ONE_OFF: sum and
 * [count]. NEW_HABIT: total and [count]. RECURRING: last amount, [cadenceDays], [dateEpochMs] = next expected day.
 * BUDGET_PACE: [subjectId] = category, [amountMinor] spent so far, [causeMinor] the pace for today, [capMinor] the
 * (prorated) cap, [count] = categories ahead. CARD_DUE: [subjectId] = account, [amountMinor] outstanding,
 * [dateEpochMs] due date, [isOverdue], [count] = card bills needing attention; no rows (it opens the card).
 */
data class Insight(
    val kind: InsightKind,
    val merchantKey: String?,
    val amountMinor: Long,
    val causeMinor: Long,
    val count: Int,
    val cadenceDays: Int,
    val dateEpochMs: Long,
    val rowIds: List<String>,
    val subjectId: String? = null,
    val capMinor: Long = 0L,
    val isOverdue: Boolean = false
)

/**
 * Picks 0-5 insights in priority order: change with cause, one-offs, budget pace, card due, new habits (up to 2),
 * upcoming recurring. A kind with nothing to say is skipped, so the strip can be empty. Web mirror: `insightStrip.ts`.
 */
object InsightStrip {
    const val MAX_INSIGHTS: Int = 5
    const val MAX_NEW_HABITS: Int = 2
    const val NEW_HABIT_MIN_ROWS: Int = 3
    const val RECURRING_MIN_OCCURRENCES: Int = 3
    const val RECURRING_LOOKAHEAD_DAYS: Int = 7
    /** A charge this many days late still shows (with its expected day) instead of vanishing. */
    const val RECURRING_LATE_DAYS: Int = 3
    /** Ahead of pace only counts once the gap is at least this share of the cap (or the cap is passed). */
    const val BUDGET_AHEAD_MIN_PERCENT: Long = 10L
    /** Same flat month as PeriodSpend's proration. */
    private const val PRORATE_DAYS: Long = 30L

    /** Cadence in days with the gap range (inclusive) a regular gap falls in. */
    private val CADENCES: List<Triple<Int, Int, Int>> = listOf(
        Triple(7, 5, 9), Triple(30, 25, 35), Triple(91, 80, 102), Triple(365, 345, 385)
    )

    fun pick(
        rows: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        scope: SpendScope,
        period: SpendPeriod,
        result: SpendComparisonResult,
        bridge: SpendBridge,
        nowEpochMs: Long,
        hideInvestments: Boolean = false,
        budgets: List<CategoryBudgetRow> = emptyList(),
        statements: List<CardStatementEntity> = emptyList(),
        /** The comparison basis periods (one, or several for an average). Default: the previous equivalent. */
        comparisonPeriods: List<SpendPeriod> = listOf(period.previousEquivalent())
    ): List<Insight> {
        val today: LocalDate = SpendPeriod.istDate(nowEpochMs)
        val windowEndMs: Long = minOf(
            period.endEpochMs, today.plusDays(1).atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()
        )
        val spends: List<TransactionEntity> = rows
            .filter { row -> scope.includes(row, accounts) && SpendFilter.kindOf(row, hideInvestments) == SpendFilter.Kind.GROSS }
            .sortedWith(compareBy({ row -> row.occurredAtEpochMs }, { row -> row.id }))
        val inWindow: List<TransactionEntity> = spends
            .filter { row -> row.occurredAtEpochMs >= period.startEpochMs && row.occurredAtEpochMs < windowEndMs }
        val out: MutableList<Insight> = mutableListOf()
        change(result, inWindow)?.let { insight: Insight -> out.add(insight) }
        oneOff(bridge)?.let { insight: Insight -> out.add(insight) }
        val isOpen: Boolean = today >= period.startDate && today < period.endDateExclusive
        if (isOpen && scope == SpendScope.Combined && period !is SpendPeriod.RollingWindow) {
            budgetPace(inWindow, budgets, period, today)?.let { insight: Insight -> out.add(insight) }
        }
        if (isOpen) {
            cardDue(statements, accounts, scope, nowEpochMs)?.let { insight: Insight -> out.add(insight) }
        }
        out.addAll(newHabits(inWindow, spends, comparisonPeriods))
        if (today < period.endDateExclusive) {
            recurring(spends, today, nowEpochMs)?.let { insight: Insight -> out.add(insight) }
        }
        return out.take(MAX_INSIGHTS)
    }

    private fun change(result: SpendComparisonResult, inWindow: List<TransactionEntity>): Insight? {
        if (result.deltaMinor == 0L) {
            return null
        }
        val cause: CauseDelta<String>? = result.topMerchantCauses.firstOrNull { c ->
            c.key != SpendBreakdown.UNKNOWN_MERCHANT && (c.deltaMinor > 0L) == (result.deltaMinor > 0L)
        }
        return Insight(
            kind = InsightKind.CHANGE,
            merchantKey = cause?.key,
            amountMinor = result.deltaMinor,
            causeMinor = cause?.deltaMinor ?: 0L,
            count = 0,
            cadenceDays = 0,
            dateEpochMs = 0L,
            rowIds = if (cause == null) emptyList() else inWindow
                .filter { row -> SpendBreakdown.merchantKey(row.merchantName) == cause.key }.map { row -> row.id }
        )
    }

    private fun oneOff(bridge: SpendBridge): Insight? {
        val flagged: List<TransactionEntity> = bridge.rows.getValue(BridgeLine.ONE_OFF)
            .sortedWith(compareBy({ row -> row.occurredAtEpochMs }, { row -> row.id }))
        val biggest: TransactionEntity = flagged.maxByOrNull { row -> row.amountMinor } ?: return null
        return Insight(
            kind = InsightKind.ONE_OFF,
            merchantKey = SpendBreakdown.merchantKey(biggest.merchantName),
            amountMinor = bridge.oneOffMinor,
            causeMinor = 0L,
            count = flagged.size,
            cadenceDays = 0,
            dateEpochMs = biggest.occurredAtEpochMs,
            rowIds = flagged.map { row -> row.id }
        )
    }

    /**
     * Budgeted categories over their cap, or ahead of today's pace by at least [BUDGET_AHEAD_MIN_PERCENT] of it.
     * Spend is gross to date (like the category causes). The monthly cap is prorated for anything but a calendar
     * month. Shows an over-cap category first, then the one furthest ahead.
     */
    private fun budgetPace(
        inWindow: List<TransactionEntity>,
        budgets: List<CategoryBudgetRow>,
        period: SpendPeriod,
        today: LocalDate
    ): Insight? {
        val elapsed: Long = ChronoUnit.DAYS.between(period.startDate, today) + 1L
        val total: Long = period.dayCount.toLong()
        val ahead: List<Insight> = budgets.filter { budget -> budget.amountMinor > 0L }.mapNotNull { budget ->
            val cap: Long = if (period is SpendPeriod.CalendarMonth) {
                budget.amountMinor
            } else {
                budget.amountMinor * total / PRORATE_DAYS
            }
            val rows: List<TransactionEntity> = inWindow.filter { row -> row.categoryId == budget.categoryId }
            val spent: Long = rows.sumOf { row -> row.amountMinor }
            val pace: Long = cap * elapsed / total
            val counts: Boolean = cap > 0L &&
                (spent > cap || (spent - pace) * 100L >= cap * BUDGET_AHEAD_MIN_PERCENT)
            if (!counts) {
                return@mapNotNull null
            }
            Insight(
                kind = InsightKind.BUDGET_PACE, merchantKey = null, amountMinor = spent, causeMinor = pace,
                count = 0, cadenceDays = 0, dateEpochMs = 0L, rowIds = rows.map { row -> row.id },
                subjectId = budget.categoryId, capMinor = cap
            )
        }
        val top: Insight = ahead
            .sortedWith(
                compareByDescending<Insight> { i -> i.amountMinor > i.capMinor }
                    .thenByDescending { i -> i.amountMinor - i.causeMinor }.thenBy { i -> i.subjectId }
            )
            .firstOrNull() ?: return null
        return top.copy(count = ahead.size)
    }

    /**
     * The first overdue, else due-soon, card bill with money still owed, in scope. Only live, approved, unarchived
     * credit cards (the same set as CardCycles), so an archived or unknown card never leads the strip.
     */
    private fun cardDue(
        statements: List<CardStatementEntity>,
        accounts: List<AccountEntity>,
        scope: SpendScope,
        nowEpochMs: Long
    ): Insight? {
        val known: Set<String> = accounts.filter { a ->
            a.kind == "CREDIT_CARD" && a.deletedAtEpochMs == null && !a.isArchived && a.isApproved
        }.map { a -> a.id }.toSet()
        val open: List<Pair<CardStatementEntity, DueGroupId>> = statements
            .filter { s -> s.deletedAtEpochMs == null && s.accountId in known && s.totalDueMinor - s.paidMinor > 0L }
            .filter { s ->
                when (scope) {
                    SpendScope.Combined -> true
                    is SpendScope.Account -> s.accountId == scope.accountId
                    is SpendScope.Selected -> s.accountId in scope.accountIds
                }
            }
            .map { s -> s to DueTimeline.classify(s.status, s.dueDateEpochMs, nowEpochMs) }
            .filter { (_, group: DueGroupId) -> group == DueGroupId.OVERDUE || group == DueGroupId.DUE_SOON }
        val (first: CardStatementEntity, group: DueGroupId) = open.sortedWith(
            compareBy<Pair<CardStatementEntity, DueGroupId>> { (_, g) -> g.ordinal }
                .thenBy { (s, _) -> s.dueDateEpochMs }.thenBy { (s, _) -> s.id }
        ).firstOrNull() ?: return null
        return Insight(
            kind = InsightKind.CARD_DUE, merchantKey = null, amountMinor = first.totalDueMinor - first.paidMinor,
            causeMinor = 0L, count = open.size, cadenceDays = 0, dateEpochMs = first.dueDateEpochMs,
            rowIds = emptyList(), subjectId = first.accountId, capMinor = first.totalDueMinor,
            isOverdue = group == DueGroupId.OVERDUE
        )
    }

    /**
     * A merchant with gross spend on [NEW_HABIT_MIN_ROWS]+ distinct IST days in the window and none at all in the
     * full comparison period(s) (not just the same days to date).
     */
    private fun newHabits(
        inWindow: List<TransactionEntity>,
        spends: List<TransactionEntity>,
        comparisonPeriods: List<SpendPeriod>
    ): List<Insight> {
        val seenBefore: Set<String> = spends
            .filter { row ->
                comparisonPeriods.any { p -> row.occurredAtEpochMs >= p.startEpochMs && row.occurredAtEpochMs < p.endEpochMs }
            }
            .map { row -> SpendBreakdown.merchantKey(row.merchantName) }
            .toSet()
        return inWindow
            .groupBy { row -> SpendBreakdown.merchantKey(row.merchantName) }
            .filter { (key: String, group: List<TransactionEntity>) ->
                key != SpendBreakdown.UNKNOWN_MERCHANT && key !in seenBefore &&
                    group.map { row -> SpendPeriod.istDate(row.occurredAtEpochMs) }.toSet().size >= NEW_HABIT_MIN_ROWS
            }
            .map { (key: String, group: List<TransactionEntity>) ->
                Insight(
                    kind = InsightKind.NEW_HABIT, merchantKey = key, amountMinor = group.sumOf { row -> row.amountMinor },
                    causeMinor = 0L, count = group.size, cadenceDays = 0, dateEpochMs = 0L,
                    rowIds = group.map { row -> row.id }
                )
            }
            .sortedWith(compareByDescending<Insight> { insight -> insight.amountMinor }.thenBy { insight -> insight.merchantKey })
            .take(MAX_NEW_HABITS)
    }

    /**
     * A merchant whose latest IST days form a run of 3+ at one cadence, allowing one irregularity in the run (a
     * missed period, or one extra purchase between two regular ones, including after the last one). The next
     * day is the run's last day plus 7 days or 1/3/12 calendar months; it shows from [RECURRING_LATE_DAYS] late
     * to [RECURRING_LOOKAHEAD_DAYS] ahead. A merchant with any in-scope spend tagged
     * [MoneyKindTags.NOT_RECURRING] is skipped (the user dismissed it).
     */
    private fun recurring(spends: List<TransactionEntity>, today: LocalDate, nowEpochMs: Long): Insight? {
        val candidates: List<Insight> = spends
            .filter { row -> row.occurredAtEpochMs <= nowEpochMs }
            .groupBy { row -> SpendBreakdown.merchantKey(row.merchantName) }
            .filter { (key: String, group: List<TransactionEntity>) ->
                key != SpendBreakdown.UNKNOWN_MERCHANT &&
                    group.none { row -> MoneyKindTags.NOT_RECURRING in TransactionTags.decode(row.tagsJson) }
            }
            .mapNotNull { (key: String, group: List<TransactionEntity>) ->
                val lastPerDay: List<TransactionEntity> = group
                    .groupBy { row -> SpendPeriod.istDate(row.occurredAtEpochMs) }
                    .toSortedMap().values.map { sameDay -> sameDay.last() }
                val days: List<LocalDate> = lastPerDay.map { row -> SpendPeriod.istDate(row.occurredAtEpochMs) }
                val (cadence: Int, run: List<Int>) = CADENCES.firstNotNullOfOrNull { c -> recurringRun(days, c)?.let { r -> c.first to r } }
                    ?: return@mapNotNull null
                val next: LocalDate = nextRecurringDay(days[run.last()], cadence)
                val away: Long = ChronoUnit.DAYS.between(today, next)
                if (away < -RECURRING_LATE_DAYS || away > RECURRING_LOOKAHEAD_DAYS) {
                    return@mapNotNull null
                }
                Insight(
                    kind = InsightKind.RECURRING, merchantKey = key, amountMinor = lastPerDay[run.last()].amountMinor,
                    causeMinor = 0L, count = run.size, cadenceDays = cadence,
                    dateEpochMs = next.atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli(),
                    rowIds = run.map { index -> lastPerDay[index].id }
                )
            }
        return candidates.sortedWith(compareBy<Insight> { insight -> insight.dateEpochMs }.thenBy { insight -> insight.merchantKey })
            .firstOrNull()
    }

    /** Indexes (ascending) of the trailing run at [cadence], or null when it has fewer than 3 days. */
    internal fun recurringRun(days: List<LocalDate>, cadence: Triple<Int, Int, Int>): List<Int>? {
        if (days.size < RECURRING_MIN_OCCURRENCES) {
            return null
        }
        // Start at the last day, or treat the last day as the one extra purchase and start one earlier.
        return listOf(days.lastIndex to false, days.lastIndex - 1 to true)
            .firstNotNullOfOrNull { (start: Int, skippedLast: Boolean) ->
                walkRun(days, cadence, start, skippedLast)?.takeIf { run -> run.size >= RECURRING_MIN_OCCURRENCES }
            }
    }

    private fun walkRun(days: List<LocalDate>, cadence: Triple<Int, Int, Int>, start: Int, irregular: Boolean): List<Int>? {
        if (start < 0) {
            return null
        }
        val (_, lo: Int, hi: Int) = cadence
        if (irregular && ChronoUnit.DAYS.between(days[start], days[start + 1]) >= lo) {
            return null
        }
        var usedIrregular: Boolean = irregular
        var anchor: Int = start
        val run: MutableList<Int> = mutableListOf(start)
        for (index in start - 1 downTo 0) {
            val gap: Long = ChronoUnit.DAYS.between(days[index], days[anchor])
            when {
                gap in lo..hi -> { run.add(index); anchor = index }
                !usedIrregular && gap in (2L * lo)..(2L * hi) -> { run.add(index); anchor = index; usedIrregular = true }
                !usedIrregular && gap < lo -> usedIrregular = true
                else -> break
            }
        }
        return run.reversed()
    }

    private fun nextRecurringDay(last: LocalDate, cadence: Int): LocalDate = when (cadence) {
        7 -> last.plusDays(7L)
        30 -> last.plusMonths(1L)
        91 -> last.plusMonths(3L)
        else -> last.plusYears(1L)
    }
}
