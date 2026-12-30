package com.ftracker.mobile.feature.settings.presentation

import com.ftracker.mobile.feature.settings.ThemePreference

sealed interface SettingsEvent {
    data object RefreshCaptureStatus : SettingsEvent
    data object StartSync : SettingsEvent
    data object StopSync : SettingsEvent
    data object CopyAddress : SettingsEvent
    data object CopyPin : SettingsEvent
    data object OpenDashboard : SettingsEvent
    data class SetTheme(val preference: ThemePreference) : SettingsEvent
    data class SetDueRemindersEnabled(val isEnabled: Boolean) : SettingsEvent
    data class SetFamiliarAutoFileEnabled(val isEnabled: Boolean) : SettingsEvent
    data class NotificationPermissionResult(
        val isGranted: Boolean,
        val showDeniedMessage: Boolean = true
    ) : SettingsEvent
}
