package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.feature.transactions.domain.StatementLineMatcher
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** IST day-aligned period: [startDate, endDateExclusive). */
sealed interface SpendPeriod {
    val startDate: LocalDate
    val endDateExclusive: LocalDate
    val dayCount: Int get() = ChronoUnit.DAYS.between(startDate, endDateExclusive).toInt()
    val startEpochMs: Long get() = startDate.atStartOfDay(IST).toInstant().toEpochMilli()
    val endEpochMs: Long get() = endDateExclusive.atStartOfDay(IST).toInstant().toEpochMilli()
    fun previousEquivalent(): SpendPeriod
    fun samePeriodLastYear(): SpendPeriod

    /** Equivalent periods before this one, nearest first. */
    fun lastNEquivalentPeriods(n: Int): List<SpendPeriod> {
        val out: MutableList<SpendPeriod> = mutableListOf()
        var p: SpendPeriod = this
        repeat(n) {
            p = p.previousEquivalent()
            out.add(p)
        }
        return out
    }

    data class CalendarMonth(val year: Int, val month: Int) : SpendPeriod {
        override val startDate: LocalDate get() = LocalDate.of(year, month, 1)
        override val endDateExclusive: LocalDate get() = startDate.plusMonths(1)
        override fun previousEquivalent(): SpendPeriod {
            val prev: LocalDate = startDate.minusMonths(1)
            return CalendarMonth(prev.year, prev.monthValue)
        }
        override fun samePeriodLastYear(): SpendPeriod = CalendarMonth(year - 1, month)
    }

    data class CustomRange(
        override val startDate: LocalDate,
        override val endDateExclusive: LocalDate
    ) : SpendPeriod {
        init {
            require(endDateExclusive > startDate) { "CustomRange must be at least one day" }
        }
        override fun previousEquivalent(): SpendPeriod =
            CustomRange(startDate.minusDays(dayCount.toLong()), startDate)
        override fun samePeriodLastYear(): SpendPeriod {
            val s: LocalDate = startDate.minusYears(1)
            return CustomRange(s, maxOf(endDateExclusive.minusYears(1), s.plusDays(1)))
        }
    }

    /** Convenience over an IST custom range; build "ending today" with [endingToday]. */
    data class RollingWindow(
        val days: Int,
        override val endDateExclusive: LocalDate
    ) : SpendPeriod {
        init {
            require(days > 0) { "RollingWindow days must be positive" }
        }
        override val startDate: LocalDate get() = endDateExclusive.minusDays(days.toLong())
        override fun previousEquivalent(): SpendPeriod = RollingWindow(days, startDate)
        override fun samePeriodLastYear(): SpendPeriod {
            val s: LocalDate = startDate.minusYears(1)
            return CustomRange(s, maxOf(endDateExclusive.minusYears(1), s.plusDays(1)))
        }
    }

    companion object {
        val IST: ZoneId = StatementLineMatcher.IST

        fun istDate(epochMs: Long): LocalDate = Instant.ofEpochMilli(epochMs).atZone(IST).toLocalDate()

        fun currentMonth(nowEpochMs: Long): CalendarMonth {
            val d: LocalDate = istDate(nowEpochMs)
            return CalendarMonth(d.year, d.monthValue)
        }

        fun rollingEndingToday(days: Int, nowEpochMs: Long): RollingWindow =
            RollingWindow(days, istDate(nowEpochMs).plusDays(1))
    }
}
