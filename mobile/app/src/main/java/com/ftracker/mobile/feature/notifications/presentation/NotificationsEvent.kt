package com.ftracker.mobile.feature.notifications.presentation

sealed interface NotificationsEvent {
    data object RefreshListenerStatus : NotificationsEvent
    data object OpenListenerSettings : NotificationsEvent
    data object ClearItems : NotificationsEvent
}
