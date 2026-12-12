package com.ftracker.mobile.feature.insights.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
