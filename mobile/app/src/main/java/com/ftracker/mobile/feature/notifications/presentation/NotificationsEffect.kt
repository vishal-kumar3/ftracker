package com.ftracker.mobile.feature.notifications.presentation

import android.content.Intent
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

sealed interface NotificationsEffect {
    data class OpenIntent(val intent: Intent) : NotificationsEffect
    data class ShowMessage(@StringRes val messageResId: Int) : NotificationsEffect
    data class ShowQuantityMessage(
        @PluralsRes val messageResId: Int,
        val quantity: Int
    ) : NotificationsEffect
}
