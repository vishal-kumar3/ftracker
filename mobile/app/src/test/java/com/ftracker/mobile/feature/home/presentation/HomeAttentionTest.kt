package com.ftracker.mobile.feature.home.presentation

import com.ftracker.mobile.R
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeAttentionTest {
    @Test
    fun resolveHeadlineRes_prioritizesCaptureThenPendingThenDues(): Unit {
        assertEquals(
            R.string.home_attention_capture_off,
            HomeAttention.resolveHeadlineRes(
                isListenerEnabled = false,
                pendingCount = 3,
                dueAttentionCount = 2
            )
        )
        assertEquals(
            R.string.home_attention_pending,
            HomeAttention.resolveHeadlineRes(
                isListenerEnabled = true,
                pendingCount = 1,
                dueAttentionCount = 2
            )
        )
        assertEquals(
            R.string.home_attention_dues,
            HomeAttention.resolveHeadlineRes(
                isListenerEnabled = true,
                pendingCount = 0,
                dueAttentionCount = 1
            )
        )
        assertEquals(
            R.string.home_attention_clear,
            HomeAttention.resolveHeadlineRes(
                isListenerEnabled = true,
                pendingCount = 0,
                dueAttentionCount = 0
            )
        )
    }
}
