package com.ftracker.mobile.feature.settings.presentation

sealed interface SettingsEvent {
    data object StartSync : SettingsEvent
    data object StopSync : SettingsEvent
    data object CopyAddress : SettingsEvent
    data object CopyPin : SettingsEvent
    data object OpenDashboard : SettingsEvent
    data class SetDueRemindersEnabled(val isEnabled: Boolean) : SettingsEvent
    data class NotificationPermissionResult(
        val isGranted: Boolean,
        val showDeniedMessage: Boolean = true
    ) : SettingsEvent
}
