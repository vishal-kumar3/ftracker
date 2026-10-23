package com.ftracker.mobile.core.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import kotlin.test.Test
import kotlin.test.assertEquals

class HapticFeedbacksTest {
    @Test
    fun resolveConfirmConstant_usesConfirmOnApi30Plus(): Unit {
        val actual: Int = HapticFeedbacks.resolveConfirmConstant(Build.VERSION_CODES.R)
        assertEquals(HapticFeedbackConstants.CONFIRM, actual)
    }

    @Test
    fun resolveConfirmConstant_fallsBackBeforeApi30(): Unit {
        val actual: Int = HapticFeedbacks.resolveConfirmConstant(Build.VERSION_CODES.Q)
        assertEquals(HapticFeedbackConstants.LONG_PRESS, actual)
    }

    @Test
    fun resolveRejectConstant_usesRejectOnApi30Plus(): Unit {
        val actual: Int = HapticFeedbacks.resolveRejectConstant(Build.VERSION_CODES.R)
        assertEquals(HapticFeedbackConstants.REJECT, actual)
    }

    @Test
    fun resolveThresholdConstant_fallsBackToConfirmBeforeApi30(): Unit {
        val actual: Int = HapticFeedbacks.resolveThresholdConstant(Build.VERSION_CODES.Q)
        assertEquals(HapticFeedbackConstants.CONFIRM, actual)
    }
}
