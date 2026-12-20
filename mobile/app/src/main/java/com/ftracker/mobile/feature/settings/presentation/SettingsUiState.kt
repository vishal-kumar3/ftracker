package com.ftracker.mobile.feature.settings.presentation

import com.ftracker.mobile.feature.settings.ThemePreference

data class SettingsUiState(
    val statusLabelResId: Int = com.ftracker.mobile.R.string.sync_status_off,
    val isStartEnabled: Boolean = true,
    val isStopEnabled: Boolean = false,
    val pin: String? = null,
    val baseUrl: String? = null,
    val serviceName: String? = null,
    val errorMessage: String? = null,
    val areDueRemindersEnabled: Boolean = false,
    val isFamiliarAutoFileEnabled: Boolean = true,
    val themePreference: ThemePreference = ThemePreference.SYSTEM
)
