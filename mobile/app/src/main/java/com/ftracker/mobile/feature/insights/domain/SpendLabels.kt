package com.ftracker.mobile.feature.insights.domain

import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Localized wording for the count-based labels; the Fragment backs it with plurals resources. */
interface SpendLabelText {
    fun lastDays(days: Int): String
    fun previousDays(days: Int): String
    fun averageMonths(count: Int): String
    fun averagePeriods(count: Int): String
}

/** Plain-language period names for "₹X more than {label}". Years appear only when not the current year. */
object SpendLabels {
    fun period(period: SpendPeriod, today: LocalDate, locale: Locale, text: SpendLabelText): String {
        if (period is SpendPeriod.RollingWindow && period.endDateExclusive == today.plusDays(1)) {
            return text.lastDays(period.days)
        }
        return base(period, today, locale)
    }

    fun comparison(basis: ComparisonBasis, today: LocalDate, locale: Locale, text: SpendLabelText): String {
        return when (basis) {
            is ComparisonBasis.Single -> {
                val p: SpendPeriod = basis.period
                if (p is SpendPeriod.RollingWindow) text.previousDays(p.days) else base(p, today, locale)
            }
            is ComparisonBasis.Average -> {
                if (basis.periods.first() is SpendPeriod.CalendarMonth) {
                    text.averageMonths(basis.periods.size)
                } else {
                    text.averagePeriods(basis.periods.size)
                }
            }
        }
    }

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
