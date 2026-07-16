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
}
