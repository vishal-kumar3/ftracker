package com.ftracker.mobile.core.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals

class BudgetProgressTest {
    @Test
    fun of_underBudget_roundsPercentAndRemaining(): Unit {
        val actual: BudgetProgress = BudgetProgress.of(4120L * 100L, 6000L * 100L)
        assertEquals(69, actual.percent)
        assertEquals(BudgetState.UNDER, actual.state)
        assertEquals(1880L * 100L, actual.remainingMinor)
        assertEquals(0L, actual.overMinor)
    }

    @Test
    fun of_nearBudget_isNear(): Unit {
        val actual: BudgetProgress = BudgetProgress.of(7580L * 100L, 8000L * 100L)
        assertEquals(95, actual.percent)
        assertEquals(BudgetState.NEAR, actual.state)
    }

    @Test
    fun of_overBudget_reportsOverMinor(): Unit {
        val actual: BudgetProgress = BudgetProgress.of(3685L * 100L, 3000L * 100L)
        assertEquals(123, actual.percent)
        assertEquals(BudgetState.OVER, actual.state)
        assertEquals(0L, actual.remainingMinor)
        assertEquals(685L * 100L, actual.overMinor)
    }

    @Test
    fun of_spentEqualsCap_isNearWithNothingLeft(): Unit {
        val actual: BudgetProgress = BudgetProgress.of(3000L * 100L, 3000L * 100L)
        assertEquals(100, actual.percent)
        assertEquals(BudgetState.NEAR, actual.state)
        assertEquals(0L, actual.remainingMinor)
    }

    @Test
    fun of_zeroCap_returnsZeroPercent(): Unit {
        val actual: BudgetProgress = BudgetProgress.of(100L, 0L)
        assertEquals(0, actual.percent)
        assertEquals(BudgetState.OVER, actual.state)
    }

    @Test
    fun of_negativeSpent_clampsToZero(): Unit {
        val actual: BudgetProgress = BudgetProgress.of(-500L, 1000L)
        assertEquals(0, actual.percent)
        assertEquals(BudgetState.UNDER, actual.state)
        assertEquals(1000L, actual.remainingMinor)
    }
}
