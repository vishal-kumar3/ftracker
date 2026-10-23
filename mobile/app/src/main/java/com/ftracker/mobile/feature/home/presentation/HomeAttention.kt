package com.ftracker.mobile.feature.home.presentation

import com.ftracker.mobile.R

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
}
