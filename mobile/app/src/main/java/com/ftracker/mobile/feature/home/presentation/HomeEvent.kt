package com.ftracker.mobile.feature.home.presentation

sealed interface HomeEvent {
    data object RefreshListenerStatus : HomeEvent
    data object OpenListenerSettings : HomeEvent
    data object OpenInbox : HomeEvent
    data object OpenAccounts : HomeEvent
}
