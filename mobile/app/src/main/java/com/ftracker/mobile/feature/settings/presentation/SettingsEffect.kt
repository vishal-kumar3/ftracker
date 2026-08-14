package com.ftracker.mobile.feature.settings.presentation

sealed interface SettingsEffect {
    data object RequestNotificationPermission : SettingsEffect
    data object RequestReminderPermissions : SettingsEffect
    data class CopyText(val value: String, val messageResId: Int) : SettingsEffect
    data class OpenUrl(val url: String) : SettingsEffect
    data class ShowMessage(val messageResId: Int) : SettingsEffect
    data class ShowTextMessage(val message: String) : SettingsEffect
}
