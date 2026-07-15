package com.ftracker.mobile.feature.home.presentation

import android.content.Intent

sealed interface HomeEffect {
    data class OpenIntent(val intent: Intent) : HomeEffect
    data object NavigateToInbox : HomeEffect
    data object NavigateToAccounts : HomeEffect
}
