package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.domain.AccountStatementDay
import java.time.LocalDate

/** What the user picked for the current period. Every kind follows "today" except [Custom]. */
sealed interface PeriodChoice {
    data object ThisMonth : PeriodChoice
    data object LastMonth : PeriodChoice
    data object Last30Days : PeriodChoice

    /** Only for [SpendScope.Account] on a credit card with a known statement day. */
    data object ThisCycle : PeriodChoice
    data object LastCycle : PeriodChoice

    /** Inclusive UI dates, mapped to a half-open [SpendPeriod.CustomRange] on resolve. */
    data class Custom(val start: LocalDate, val endInclusive: LocalDate) : PeriodChoice
}

sealed interface ComparisonChoice {
    data object Previous : ComparisonChoice
    data object SameLastYear : ComparisonChoice
    data object Average3 : ComparisonChoice

    data class Custom(val start: LocalDate, val endInclusive: LocalDate) : ComparisonChoice
}

data class ResolvedSpendChoice(
    val period: SpendPeriod,
    val basis: ComparisonBasis
)

/** The stored choice made safe for today's accounts, plus what resolving it needs. */
data class EffectiveSpendChoice(
    val choice: SpendChoice,
    val account: AccountEntity?,
    val statementDay: Int?
)

/** Persisted Home choice: scope, current period, comparison, and same-day-to-date. */
data class SpendChoice(
    val period: PeriodChoice = PeriodChoice.ThisMonth,
    val comparison: ComparisonChoice = ComparisonChoice.Previous,
    val sameDayToDate: Boolean = true,
    val scope: SpendScope = SpendScope.Combined,
    /** Investment-tagged debits leave spend (hero, bridge, comparison). Off by default. */
    val hideInvestments: Boolean = false
) {
    val isCycle: Boolean get() = period == PeriodChoice.ThisCycle || period == PeriodChoice.LastCycle

    /** [statementDay] is the scoped card's resolved day. A cycle without one resolves as this month. */
    fun resolve(nowEpochMs: Long, statementDay: Int? = null): ResolvedSpendChoice {
        val cycleDay: Int? = statementDay.takeIf { scope is SpendScope.Account }
        val current: SpendPeriod = when (period) {
            PeriodChoice.ThisMonth -> SpendPeriod.currentMonth(nowEpochMs)
            PeriodChoice.LastMonth -> SpendPeriod.currentMonth(nowEpochMs).previousEquivalent()
            PeriodChoice.Last30Days -> SpendPeriod.rollingEndingToday(ROLLING_DAYS, nowEpochMs)
            PeriodChoice.ThisCycle -> cycleDay?.let { day: Int -> SpendPeriod.currentCycle(day, nowEpochMs) }
                ?: SpendPeriod.currentMonth(nowEpochMs)
            PeriodChoice.LastCycle -> cycleDay?.let { day: Int ->
                SpendPeriod.currentCycle(day, nowEpochMs).previousEquivalent()
            } ?: SpendPeriod.currentMonth(nowEpochMs)
            is PeriodChoice.Custom -> SpendPeriod.CustomRange(period.start, period.endInclusive.plusDays(1))
        }
        val basis: ComparisonBasis = when (comparison) {
            ComparisonChoice.Previous -> ComparisonBasis.Single(current.previousEquivalent())
            ComparisonChoice.SameLastYear -> ComparisonBasis.Single(current.samePeriodLastYear())
            ComparisonChoice.Average3 -> ComparisonBasis.Average(current.lastNEquivalentPeriods(AVERAGE_COUNT))
            is ComparisonChoice.Custom ->
                ComparisonBasis.Single(SpendPeriod.CustomRange(comparison.start, comparison.endInclusive.plusDays(1)))
        }
        return ResolvedSpendChoice(current, basis)
    }

    /** Gone, archived, or unapproved account → Combined + This month. Cycle with no resolvable day (Combined, or unknown day) → This month. */
    fun sanitize(accountExists: Boolean, statementDay: Int?): SpendChoice = when {
        scope is SpendScope.Account && !accountExists ->
            copy(scope = SpendScope.Combined, period = PeriodChoice.ThisMonth)
        isCycle && (scope !is SpendScope.Account || statementDay == null) -> copy(period = PeriodChoice.ThisMonth)
        else -> this
    }

    /** Only a live, approved, unarchived account can be scoped (the pickers' list); anything else falls back. */
    fun effective(accounts: List<AccountEntity>, statements: List<CardStatementEntity>): EffectiveSpendChoice {
        val selected: SpendScope.Selected? = scope as? SpendScope.Selected
        if (selected != null) {
            val liveIds: List<String> = selected.accountIds.filter { id: String ->
                accounts.any { row: AccountEntity ->
                    row.id == id && row.deletedAtEpochMs == null && row.isApproved && !row.isArchived
                }
            }
            val collapsed: SpendScope = SpendScope.ofIds(liveIds)
            if (collapsed is SpendScope.Combined) {
                return EffectiveSpendChoice(copy(scope = SpendScope.Combined, period = PeriodChoice.ThisMonth), null, null)
            }
            if (collapsed is SpendScope.Account) {
                return copy(scope = collapsed).effective(accounts, statements)
            }
            return EffectiveSpendChoice(
                copy(scope = collapsed).sanitize(accountExists = true, statementDay = null),
                null,
                null
            )
        }
        val account: AccountEntity? = (scope as? SpendScope.Account)?.let { s: SpendScope.Account ->
            accounts.firstOrNull { row: AccountEntity ->
                row.id == s.accountId && row.deletedAtEpochMs == null && row.isApproved && !row.isArchived
            }
        }
        val day: Int? = account?.let { row: AccountEntity -> AccountStatementDay.resolve(row, statements) }
        return EffectiveSpendChoice(sanitize(account != null, day), account, day)
    }

    /** Picking a scope picks its default period: This cycle for a card with a known day, else This month. */
    fun withScope(next: SpendScope, statementDay: Int?): SpendChoice = copy(
        scope = next,
        period = if (next is SpendScope.Account && statementDay != null) {
            PeriodChoice.ThisCycle
        } else {
            PeriodChoice.ThisMonth
        }
    )

    companion object {
        const val ROLLING_DAYS: Int = 30
        const val AVERAGE_COUNT: Int = 3

        /** Missing, unknown, or invalid stored values fall back to the defaults. */
        fun fromStored(
            period: String?,
            periodStart: String?,
            periodEnd: String?,
            comparison: String?,
            comparisonStart: String?,
            comparisonEnd: String?,
            sameDayToDate: Boolean?,
            scopeAccountId: String? = null,
            hideInvestments: Boolean? = null,
            scopeAccountIds: String? = null
        ): SpendChoice {
            val periodChoice: PeriodChoice = when (period) {
                "last_month" -> PeriodChoice.LastMonth
                "last_30" -> PeriodChoice.Last30Days
                "this_cycle" -> PeriodChoice.ThisCycle
                "last_cycle" -> PeriodChoice.LastCycle
                "custom" -> range(periodStart, periodEnd)?.let { PeriodChoice.Custom(it.first, it.second) }
                else -> null
            } ?: PeriodChoice.ThisMonth
            val comparisonChoice: ComparisonChoice = when (comparison) {
                "last_year" -> ComparisonChoice.SameLastYear
                "average_3" -> ComparisonChoice.Average3
                "custom" -> range(comparisonStart, comparisonEnd)?.let { ComparisonChoice.Custom(it.first, it.second) }
                else -> null
            } ?: ComparisonChoice.Previous
            val selectedIds: List<String> = scopeAccountIds
                ?.split(',')
                ?.map { id: String -> id.trim() }
                ?.filter { id: String -> id.isNotEmpty() }
                ?: emptyList()
            val fromSelected: SpendScope = SpendScope.ofIds(selectedIds)
            val scope: SpendScope = if (fromSelected !is SpendScope.Combined) {
                fromSelected
            } else {
                scopeAccountId?.takeIf { id: String -> id.isNotBlank() }
                    ?.let { id: String -> SpendScope.Account(id) }
                    ?: SpendScope.Combined
            }
            return SpendChoice(periodChoice, comparisonChoice, sameDayToDate ?: true, scope, hideInvestments ?: false)
        }

        private fun range(start: String?, end: String?): Pair<LocalDate, LocalDate>? {
            val s: LocalDate = runCatching { LocalDate.parse(start) }.getOrNull() ?: return null
            val e: LocalDate = runCatching { LocalDate.parse(end) }.getOrNull() ?: return null
            return if (e >= s) s to e else null
        }

        fun periodKey(choice: PeriodChoice): String = when (choice) {
            PeriodChoice.ThisMonth -> "this_month"
            PeriodChoice.LastMonth -> "last_month"
            PeriodChoice.Last30Days -> "last_30"
            PeriodChoice.ThisCycle -> "this_cycle"
            PeriodChoice.LastCycle -> "last_cycle"
            is PeriodChoice.Custom -> "custom"
        }

        fun comparisonKey(choice: ComparisonChoice): String = when (choice) {
            ComparisonChoice.Previous -> "previous"
            ComparisonChoice.SameLastYear -> "last_year"
            ComparisonChoice.Average3 -> "average_3"
            is ComparisonChoice.Custom -> "custom"
        }
    }
}
