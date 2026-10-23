package com.ftracker.mobile.core.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Light haptics for primary interactions.
 * ponytail: platform View haptics only; escalate to VibrationEffect if we need custom waveforms.
 */
object HapticFeedbacks {
    fun performClick(view: View): Boolean {
        return view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    fun performConfirm(view: View): Boolean {
        val feedbackConstant: Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        return view.performHapticFeedback(feedbackConstant)
    }

    fun resolveConfirmConstant(sdkInt: Int): Int {
        return if (sdkInt >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
    }
}
