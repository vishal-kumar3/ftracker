package com.ftracker.mobile.feature.home.presentation

import com.ftracker.mobile.R

enum class HomeNeedsRow { CAPTURE_OFF, CAPTURE_PAUSED, INBOX, DUES }

object HomeAttention {
    fun resolveHeadlineRes(
        isListenerEnabled: Boolean,
        pendingCount: Int,
        dueAttentionCount: Int
    ): Int {
        return when {
            !isListenerEnabled -> R.string.home_attention_capture_off
            pendingCount > 0 -> R.string.home_attention_pending
            dueAttentionCount > 0 -> R.string.home_attention_dues
            else -> R.string.home_attention_clear
        }
    }

    fun needsRows(state: HomeUiState): List<HomeNeedsRow> {
        val rows: MutableList<HomeNeedsRow> = mutableListOf()
        if (!state.isListenerEnabled) {
            rows.add(HomeNeedsRow.CAPTURE_OFF)
        } else if (!state.isCaptureLikelyAlive) {
            rows.add(HomeNeedsRow.CAPTURE_PAUSED)
        }
        if (state.pendingCount > 0) {
            rows.add(HomeNeedsRow.INBOX)
        }
        if (state.dueAttentionCount > 0) {
            rows.add(HomeNeedsRow.DUES)
        }
        return rows
    }

    fun isFirstRun(state: HomeUiState): Boolean {
        return state.periodSpend != null &&
            !state.isListenerEnabled &&
            state.pendingCount == 0 &&
            state.nextDue == null &&
            state.dueAttentionCount == 0 &&
            state.accounts.none { account -> account.isApproved && !account.isArchived } &&
            state.ledgerItems.isEmpty() &&
            state.ledgerQuery.isBlank()
    }

    /** Capture is on and nothing has arrived yet. */
    fun isWaitingForFirstAlert(state: HomeUiState): Boolean {
        return state.periodSpend != null &&
            !state.hasTransactions &&
            state.isListenerEnabled &&
            state.isCaptureLikelyAlive &&
            state.pendingCount == 0 &&
            state.dueTimelineItems.isEmpty()
    }

    fun showsAllClear(state: HomeUiState): Boolean {
        return state.periodSpend != null && !isFirstRun(state) && needsRows(state).isEmpty()
    }

    fun showsNeeds(state: HomeUiState): Boolean {
        return state.periodSpend != null && !isFirstRun(state) && needsRows(state).isNotEmpty()
    }
}
