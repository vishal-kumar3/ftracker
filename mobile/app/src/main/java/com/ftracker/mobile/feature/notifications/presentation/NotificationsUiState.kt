package com.ftracker.mobile.feature.notifications.presentation

import com.ftracker.mobile.core.notifications.CapturedNotification

data class NotificationsUiState(
    val isListenerEnabled: Boolean = false,
    val items: List<CapturedNotification> = emptyList()
)
