package com.ftracker.mobile.feature.insights.domain

import java.time.LocalDate
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

internal val TestSpendLabelText: SpendLabelText = object : SpendLabelText {
    override fun lastDays(days: Int): String = "Last $days days"
    override fun previousDays(days: Int): String = "the previous $days days"
    override fun averageMonths(count: Int): String = "the average of the last $count months"
    override fun averagePeriods(count: Int): String = "the average of the last $count periods"
}

class SpendLabelsTest {
    private val text: SpendLabelText = TestSpendLabelText
    private val today: LocalDate = LocalDate.of(2026, 10, 15)

    @Test
    fun countLabelsComeFromTheProvider(): Unit {
        val rolling: SpendPeriod = SpendPeriod.rollingEndingToday(30, 1_791_000_000_000L)
        val today: LocalDate = SpendPeriod.istDate(1_791_000_000_000L)
        assertEquals("Last 30 days", SpendLabels.period(rolling, today, Locale.ENGLISH, text))
        assertEquals(
            "the previous 30 days",
            SpendLabels.comparison(ComparisonBasis.Single(rolling.previousEquivalent()), today, Locale.ENGLISH, text)
        )
        val months: List<SpendPeriod> = SpendPeriod.CalendarMonth(2026, 10).lastNEquivalentPeriods(3)
        assertEquals(
            "the average of the last 3 months",
            SpendLabels.comparison(ComparisonBasis.Average(months), today, Locale.ENGLISH, text)
        )
    }

    @Test
    fun monthNamesStayOnJavaTime(): Unit {
        assertEquals("September", SpendLabels.period(SpendPeriod.CalendarMonth(2026, 9), today, Locale.ENGLISH, text))
        assertEquals("September 2025", SpendLabels.period(SpendPeriod.CalendarMonth(2025, 9), today, Locale.ENGLISH, text))
    }
}
