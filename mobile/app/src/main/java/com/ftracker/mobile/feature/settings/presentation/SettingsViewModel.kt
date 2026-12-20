package com.ftracker.mobile.feature.settings.presentation

import android.app.Application
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.core.network.SyncForegroundService
import com.ftracker.mobile.core.network.SyncSessionState
import com.ftracker.mobile.core.network.SyncSessionStore
import com.ftracker.mobile.feature.accounts.reminders.ReminderPreferences
import com.ftracker.mobile.feature.settings.AutoFilePreferences
import com.ftracker.mobile.feature.settings.ThemePreference
import com.ftracker.mobile.feature.settings.ThemePreferences
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SettingsViewModel internal constructor(
    private val sessionStore: SyncSessionStore,
    initialAreDueRemindersEnabled: Boolean,
    initialIsFamiliarAutoFileEnabled: Boolean,
    initialTheme: ThemePreference,
    private val persistDueReminders: (Boolean) -> Unit,
    private val persistFamiliarAutoFile: (Boolean) -> Unit,
    private val persistTheme: (ThemePreference) -> Unit,
    private val startSync: () -> Unit,
    private val stopSync: () -> Unit,
) : ViewModel() {
    constructor(application: Application) : this(
        sessionStore = (application as FtrackerApplication).syncSessionStore,
        initialAreDueRemindersEnabled = ReminderPreferences(application).areDueRemindersEnabled(),
        initialIsFamiliarAutoFileEnabled = AutoFilePreferences(application).isFamiliarAutoFileEnabled(),
        initialTheme = ThemePreferences(application).get(),
        persistDueReminders = { isEnabled: Boolean ->
            ReminderPreferences(application).setDueRemindersEnabled(isEnabled)
        },
        persistFamiliarAutoFile = { isEnabled: Boolean ->
            AutoFilePreferences(application).setFamiliarAutoFileEnabled(isEnabled)
        },
        persistTheme = { preference: ThemePreference ->
            ThemePreferences(application).set(preference)
        },
        startSync = { SyncForegroundService.start(application) },
        stopSync = { SyncForegroundService.stop(application) },
    )

    private val mutableUiState: MutableStateFlow<SettingsUiState> = MutableStateFlow(
        SettingsUiState(
            areDueRemindersEnabled = initialAreDueRemindersEnabled,
            isFamiliarAutoFileEnabled = initialIsFamiliarAutoFileEnabled,
            themePreference = initialTheme
        )
    )
    val uiState: StateFlow<SettingsUiState> = mutableUiState.asStateFlow()
    private val mutableEffects: MutableSharedFlow<SettingsEffect> = MutableSharedFlow()
    val effects: SharedFlow<SettingsEffect> = mutableEffects.asSharedFlow()
    private var pendingStartAfterPermission: Boolean = false

    init {
        viewModelScope.launch {
            sessionStore.state.collect { state ->
                mutableUiState.update { current ->
                    mapState(
                        state = state,
                        areDueRemindersEnabled = current.areDueRemindersEnabled,
                        isFamiliarAutoFileEnabled = current.isFamiliarAutoFileEnabled,
                        themePreference = current.themePreference
                    )
                }
            }
        }
    }

    fun onEvent(event: SettingsEvent): Unit {
        when (event) {
            SettingsEvent.StartSync -> requestStartSync()
            SettingsEvent.StopSync -> stopSync()
            SettingsEvent.CopyAddress -> {
                val baseUrl: String = mutableUiState.value.baseUrl ?: return
                viewModelScope.launch {
                    mutableEffects.emit(SettingsEffect.CopyText(baseUrl, R.string.sync_address_copied))
                }
            }
            SettingsEvent.CopyPin -> {
                val pin: String = mutableUiState.value.pin ?: return
                viewModelScope.launch {
                    mutableEffects.emit(SettingsEffect.CopyText(pin, R.string.sync_pin_copied))
                }
            }
            SettingsEvent.OpenDashboard -> {
                val url: String = mutableUiState.value.baseUrl ?: "http://127.0.0.1:8080/"
                viewModelScope.launch {
                    mutableEffects.emit(SettingsEffect.OpenUrl(url))
                }
            }
            is SettingsEvent.SetTheme -> {
                persistTheme(event.preference)
                mutableUiState.update { current ->
                    current.copy(themePreference = event.preference)
                }
            }
            is SettingsEvent.SetDueRemindersEnabled -> {
                persistDueReminders(event.isEnabled)
                mutableUiState.update { current ->
                    current.copy(areDueRemindersEnabled = event.isEnabled)
                }
                if (event.isEnabled) {
                    viewModelScope.launch {
                        mutableEffects.emit(SettingsEffect.RequestReminderPermissions)
                    }
                }
            }
            is SettingsEvent.SetFamiliarAutoFileEnabled -> {
                persistFamiliarAutoFile(event.isEnabled)
                mutableUiState.update { current ->
                    current.copy(isFamiliarAutoFileEnabled = event.isEnabled)
                }
            }
            is SettingsEvent.NotificationPermissionResult -> {
                if (!pendingStartAfterPermission) {
                    return
                }
                pendingStartAfterPermission = false
                if (!event.isGranted &&
                    event.showDeniedMessage &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ) {
                    viewModelScope.launch {
                        mutableEffects.emit(
                            SettingsEffect.ShowMessage(R.string.sync_notification_permission_denied)
                        )
                    }
                }
                startSync()
            }
        }
    }

    private fun requestStartSync(): Unit {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pendingStartAfterPermission = true
            viewModelScope.launch {
                mutableEffects.emit(SettingsEffect.RequestNotificationPermission)
            }
            return
        }
        startSync()
    }

    private fun mapState(
        state: SyncSessionState,
        areDueRemindersEnabled: Boolean,
        isFamiliarAutoFileEnabled: Boolean,
        themePreference: ThemePreference
    ): SettingsUiState {
        return when (state) {
            SyncSessionState.Off -> SettingsUiState(
                statusLabelResId = R.string.sync_status_off,
                isStartEnabled = true,
                isStopEnabled = false,
                areDueRemindersEnabled = areDueRemindersEnabled,
                isFamiliarAutoFileEnabled = isFamiliarAutoFileEnabled,
                themePreference = themePreference
            )
            SyncSessionState.Starting -> SettingsUiState(
                statusLabelResId = R.string.sync_status_starting,
                isStartEnabled = false,
                isStopEnabled = false,
                areDueRemindersEnabled = areDueRemindersEnabled,
                isFamiliarAutoFileEnabled = isFamiliarAutoFileEnabled,
                themePreference = themePreference
            )
            is SyncSessionState.Active -> SettingsUiState(
                statusLabelResId = R.string.sync_status_active,
                isStartEnabled = false,
                isStopEnabled = true,
                pin = state.pin,
                baseUrl = state.baseUrl,
                serviceName = state.serviceName,
                areDueRemindersEnabled = areDueRemindersEnabled,
                isFamiliarAutoFileEnabled = isFamiliarAutoFileEnabled,
                themePreference = themePreference
            )
            SyncSessionState.Stopping -> SettingsUiState(
                statusLabelResId = R.string.sync_status_stopping,
                isStartEnabled = false,
                isStopEnabled = false,
                areDueRemindersEnabled = areDueRemindersEnabled,
                isFamiliarAutoFileEnabled = isFamiliarAutoFileEnabled,
                themePreference = themePreference
            )
            is SyncSessionState.Error -> SettingsUiState(
                statusLabelResId = R.string.sync_status_error,
                isStartEnabled = true,
                isStopEnabled = false,
                errorMessage = state.message,
                areDueRemindersEnabled = areDueRemindersEnabled,
                isFamiliarAutoFileEnabled = isFamiliarAutoFileEnabled,
                themePreference = themePreference
            )
        }
    }
}
