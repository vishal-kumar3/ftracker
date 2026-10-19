package com.ftracker.mobile.core.ui.components

enum class BudgetState { UNDER, NEAR, OVER }

data class BudgetProgress(
    val percent: Int,
    val state: BudgetState,
    val remainingMinor: Long,
    val overMinor: Long
) {
    companion object {
        // ponytail: fixed 85% near line; switch to pace-aware once screens pass a pace fraction.
        const val NEAR_PERCENT: Int = 85

        fun of(spentMinor: Long, capMinor: Long): BudgetProgress {
            val spent: Long = spentMinor.coerceAtLeast(0L)
            val percent: Int = if (capMinor > 0L) {
                ((spent * 100L + capMinor / 2L) / capMinor).toInt()
            } else {
                0
            }
            val state: BudgetState = when {
                spent > capMinor -> BudgetState.OVER
                percent >= NEAR_PERCENT -> BudgetState.NEAR
                else -> BudgetState.UNDER
            }
            return BudgetProgress(
                percent = percent,
                state = state,
                remainingMinor = (capMinor - spent).coerceAtLeast(0L),
                overMinor = (spent - capMinor).coerceAtLeast(0L)
            )
        }
    }
}
