package com.ftracker.mobile.feature.settings.presentation

import com.ftracker.mobile.feature.accounts.domain.DueTimelineItem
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
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val isListenerEnabled: Boolean = false,
    val isCaptureLikelyAlive: Boolean = false,
    val isBatteryUnrestricted: Boolean = false,
    val readTodayCount: Int = 0,
    val notUnderstoodTodayCount: Int = 0,
    val toCheckCount: Int = 0,
    val lastAlertAtEpochMs: Long? = null,
    val upcomingDueItems: List<DueTimelineItem> = emptyList()
)
