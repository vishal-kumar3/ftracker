package com.ftracker.mobile.feature.home.presentation

import android.content.Intent

sealed interface HomeEffect {
    data class OpenIntent(val intent: Intent) : HomeEffect
    data class ShowMessage(val messageResId: Int) : HomeEffect
    data object OpenInbox : HomeEffect
    data object OpenAccounts : HomeEffect
}
