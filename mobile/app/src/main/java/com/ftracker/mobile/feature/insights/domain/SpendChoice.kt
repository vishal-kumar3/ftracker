package com.ftracker.mobile.feature.insights.domain

import java.time.LocalDate

/** What the user picked for the current period. Every kind follows "today" except [Custom]. */
sealed interface PeriodChoice {
    data object ThisMonth : PeriodChoice
    data object LastMonth : PeriodChoice
    data object Last30Days : PeriodChoice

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

/** Persisted Home choice: current period, comparison, and same-day-to-date. Combined scope only. */
data class SpendChoice(
    val period: PeriodChoice = PeriodChoice.ThisMonth,
    val comparison: ComparisonChoice = ComparisonChoice.Previous,
    val sameDayToDate: Boolean = true
) {
    fun resolve(nowEpochMs: Long): ResolvedSpendChoice {
        val current: SpendPeriod = when (period) {
            PeriodChoice.ThisMonth -> SpendPeriod.currentMonth(nowEpochMs)
            PeriodChoice.LastMonth -> SpendPeriod.currentMonth(nowEpochMs).previousEquivalent()
            PeriodChoice.Last30Days -> SpendPeriod.rollingEndingToday(ROLLING_DAYS, nowEpochMs)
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
            sameDayToDate: Boolean?
        ): SpendChoice {
            val periodChoice: PeriodChoice = when (period) {
                "last_month" -> PeriodChoice.LastMonth
                "last_30" -> PeriodChoice.Last30Days
                "custom" -> range(periodStart, periodEnd)?.let { PeriodChoice.Custom(it.first, it.second) }
                else -> null
            } ?: PeriodChoice.ThisMonth
            val comparisonChoice: ComparisonChoice = when (comparison) {
                "last_year" -> ComparisonChoice.SameLastYear
                "average_3" -> ComparisonChoice.Average3
                "custom" -> range(comparisonStart, comparisonEnd)?.let { ComparisonChoice.Custom(it.first, it.second) }
                else -> null
            } ?: ComparisonChoice.Previous
            return SpendChoice(periodChoice, comparisonChoice, sameDayToDate ?: true)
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
