package com.ftracker.mobile.feature.accounts.data.local

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UtilizationTargetTest {
    @Test
    fun aboveIsExactAtOrOverTheTarget(): Unit {
        // ₹30,000 of ₹1,00,000 is exactly 30%.
        assertTrue(UtilizationTarget.isAbove(3_000_000L, 10_000_000L, 30))
        // ₹29,999.99 rounds to 30% but is below the target.
        assertFalse(UtilizationTarget.isAbove(2_999_999L, 10_000_000L, 30))
    }

    @Test
    fun offMissingLimitOrBadTargetNeverFlags(): Unit {
        assertFalse(UtilizationTarget.isAbove(9_000_000L, 10_000_000L, UtilizationTarget.OFF))
        assertFalse(UtilizationTarget.isAbove(9_000_000L, 0L, 30))
        assertFalse(UtilizationTarget.isAbove(9_000_000L, 10_000_000L, 101))
        assertTrue(UtilizationTarget.isValid(0) && UtilizationTarget.isValid(100))
        assertFalse(UtilizationTarget.isValid(-1) || UtilizationTarget.isValid(101))
    }
}
