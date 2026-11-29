package com.ftracker.mobile.feature.insights.domain

import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Localized wording for the count-based and card labels; the Fragment backs it with resources. */
interface SpendLabelText {
    fun lastDays(days: Int): String
    fun previousDays(days: Int): String
    fun averageMonths(count: Int): String
    fun averagePeriods(count: Int): String
    fun averageCycles(count: Int): String

    /** "cycle 5 Mar–4 Apr" */
    fun cycle(range: String): String

    /** "HDFC ••••1234 cycle 5 Mar–4 Apr" */
    fun cardCycle(account: String, range: String): String

    /** "HDFC ••••1234 · April" */
    fun scoped(account: String, label: String): String
}

/** Plain-language period names for "₹X more than {label}". Years appear only when not the current year. */
object SpendLabels {
    /** [accountName] is set for a one-account scope. */
    fun period(
        period: SpendPeriod,
        today: LocalDate,
        locale: Locale,
        text: SpendLabelText,
        accountName: String? = null
    ): String {
        if (period is SpendPeriod.CardCycle) {
            val r: String = cycleRange(period, today, locale)
            return if (accountName == null) text.cycle(r) else text.cardCycle(accountName, r)
        }
        val label: String = if (period is SpendPeriod.RollingWindow && period.endDateExclusive == today.plusDays(1)) {
            text.lastDays(period.days)
        } else {
            base(period, today, locale)
        }
        return if (accountName == null) label else text.scoped(accountName, label)
    }

    fun comparison(basis: ComparisonBasis, today: LocalDate, locale: Locale, text: SpendLabelText): String {
        return when (basis) {
            is ComparisonBasis.Single -> when (val p: SpendPeriod = basis.period) {
                is SpendPeriod.RollingWindow -> text.previousDays(p.days)
                is SpendPeriod.CardCycle -> text.cycle(cycleRange(p, today, locale))
                else -> base(p, today, locale)
            }
            is ComparisonBasis.Average -> when (basis.periods.first()) {
                is SpendPeriod.CalendarMonth -> text.averageMonths(basis.periods.size)
                is SpendPeriod.CardCycle -> text.averageCycles(basis.periods.size)
                else -> text.averagePeriods(basis.periods.size)
            }
        }
    }

    private fun cycleRange(cycle: SpendPeriod.CardCycle, today: LocalDate, locale: Locale): String =
        range(cycle.startDate, cycle.endDateExclusive.minusDays(1), today, locale)

    private fun base(period: SpendPeriod, today: LocalDate, locale: Locale): String {
        if (period is SpendPeriod.CalendarMonth) {
            val name: String = java.time.Month.of(period.month).getDisplayName(TextStyle.FULL, locale)
            return if (period.year == today.year) name else "$name ${period.year}"
        }
        return range(period.startDate, period.endDateExclusive.minusDays(1), today, locale)
    }

    fun range(start: LocalDate, endInclusive: LocalDate, today: LocalDate, locale: Locale): String {
        fun day(d: LocalDate): String {
            val month: String = d.month.getDisplayName(TextStyle.SHORT, locale)
            return if (d.year == today.year) "${d.dayOfMonth} $month" else "${d.dayOfMonth} $month ${d.year}"
        }
        return "${day(start)}–${day(endInclusive)}"
    }
}
