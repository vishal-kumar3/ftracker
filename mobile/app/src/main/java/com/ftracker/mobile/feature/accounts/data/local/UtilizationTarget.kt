package com.ftracker.mobile.feature.accounts.data.local

/** Per-card utilization target. Phone source of truth; the web mirrors it read-only. */
object UtilizationTarget {
    const val DEFAULT_PERCENT: Int = 30
    const val OFF: Int = 0
    const val MAX_PERCENT: Int = 100

    fun isValid(percent: Int): Boolean = percent in OFF..MAX_PERCENT

    /** True when the target is on and used credit is at or above it (exact, not the rounded percent). */
    fun isAbove(usedMinor: Long, creditLimitMinor: Long, targetPercent: Int): Boolean {
        if (creditLimitMinor <= 0L || targetPercent !in 1..MAX_PERCENT) {
            return false
        }
        return usedMinor * 100L >= creditLimitMinor * targetPercent
    }
}
