package com.ftracker.mobile.feature.settings.presentation

import android.app.Application
import android.os.PowerManager
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.core.notifications.CaptureHeartbeat
import com.ftracker.mobile.core.network.SyncForegroundService
import com.ftracker.mobile.core.network.SyncSessionState
import com.ftracker.mobile.core.network.SyncSessionStore
import com.ftracker.mobile.feature.accounts.domain.DueTimelineItem
import com.ftracker.mobile.feature.accounts.reminders.ReminderPreferences
import com.ftracker.mobile.feature.settings.AutoFilePreferences
import com.ftracker.mobile.feature.settings.ThemePreference
import com.ftracker.mobile.feature.settings.ThemePreferences
import com.ftracker.mobile.feature.transactions.domain.CaptureCounts
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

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
    private val observeCaptureCounts: (Long) -> Flow<CaptureCounts> = { flowOf(CaptureCounts()) },
    private val observeInbox: () -> Flow<List<TransactionInboxItem>> = { flowOf(emptyList()) },
    private val observeDueItems: () -> Flow<List<DueTimelineItem>> = { flowOf(emptyList()) },
    private val readListenerStatus: () -> Pair<Boolean, Boolean> = { false to false },
    private val readBatteryUnrestricted: () -> Boolean = { false },
    private val nowEpochMs: () -> Long = System::currentTimeMillis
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
        observeCaptureCounts = { dayStartEpochMs: Long ->
            (application as FtrackerApplication).transactionInboxRepository
                .observeCaptureCounts(dayStartEpochMs)
        },
        observeInbox = { (application as FtrackerApplication).transactionInboxRepository.observePendingInbox() },
        observeDueItems = {
            val ftrackerApplication: FtrackerApplication = application as FtrackerApplication
            combine(
                ftrackerApplication.accountRepository.observeAccounts(),
                ftrackerApplication.accountRepository.observeStatements()
            ) { accounts, statements ->
                com.ftracker.mobile.feature.accounts.domain.DueTimeline.build(
                    statements = statements,
                    accounts = accounts,
                    nowEpochMs = System.currentTimeMillis()
                ).flatMap { group -> group.items }
                    .filter { item -> item.group != com.ftracker.mobile.feature.accounts.domain.DueGroupId.PAID }
            }
        },
        readListenerStatus = {
            val isEnabled: Boolean = androidx.core.app.NotificationManagerCompat
                .getEnabledListenerPackages(application)
                .contains(application.packageName)
            val isAlive: Boolean = CaptureHeartbeat.isLikelyAlive(
                enabledInSettings = isEnabled,
                connectedAtEpochMs = CaptureHeartbeat.connectedAtEpochMs(application),
                disconnectedAtEpochMs = CaptureHeartbeat.disconnectedAtEpochMs(application)
            )
            isEnabled to isAlive
        },
        readBatteryUnrestricted = {
            application.getSystemService(PowerManager::class.java)
                ?.isIgnoringBatteryOptimizations(application.packageName) ?: false
        },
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
    private var captureCountsJob: kotlinx.coroutines.Job? = null

    init {
        viewModelScope.launch {
            sessionStore.state.collect { state ->
                mutableUiState.update { current ->
                    mapSessionState(state, current)
                }
            }
        }
        viewModelScope.launch {
            observeDueItems().collect { items ->
                mutableUiState.update { current -> current.copy(upcomingDueItems = items) }
            }
        }
        refreshCaptureStatus()
    }

    fun onEvent(event: SettingsEvent): Unit {
        when (event) {
            SettingsEvent.RefreshCaptureStatus -> refreshCaptureStatus()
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

    private fun refreshCaptureStatus(): Unit {
        val listenerStatus: Pair<Boolean, Boolean> = readListenerStatus()
        mutableUiState.update { current ->
            current.copy(
                isListenerEnabled = listenerStatus.first,
                isCaptureLikelyAlive = listenerStatus.second,
                isBatteryUnrestricted = readBatteryUnrestricted()
            )
        }
        captureCountsJob?.cancel()
        val istZone: ZoneId = ZoneId.of("Asia/Kolkata")
        val dayStartEpochMs: Long = Instant.ofEpochMilli(nowEpochMs())
            .atZone(istZone)
            .toLocalDate()
            .atStartOfDay(istZone)
            .toInstant()
            .toEpochMilli()
        captureCountsJob = viewModelScope.launch {
            combine(observeCaptureCounts(dayStartEpochMs), observeInbox()) { counts, inbox ->
                SettingsCaptureSummary(
                    readTodayCount = counts.readCount,
                    notUnderstoodTodayCount = counts.notUnderstoodCount,
                    toCheckCount = inbox.count { item -> !item.isReviewed && item.hasParsedTransaction },
                    lastAlertAtEpochMs = counts.lastAlertAtEpochMs
                )
            }.collect { summary ->
                mutableUiState.update { current ->
                    current.copy(
                        readTodayCount = summary.readTodayCount,
                        notUnderstoodTodayCount = summary.notUnderstoodTodayCount,
                        toCheckCount = summary.toCheckCount,
                        lastAlertAtEpochMs = summary.lastAlertAtEpochMs
                    )
                }
            }
        }
    }

    private fun mapSessionState(state: SyncSessionState, current: SettingsUiState): SettingsUiState {
        return when (state) {
            SyncSessionState.Off -> current.copy(
                statusLabelResId = R.string.sync_status_off,
                isStartEnabled = true,
                isStopEnabled = false,
                pin = null,
                baseUrl = null,
                serviceName = null,
                errorMessage = null
            )
            SyncSessionState.Starting -> current.copy(
                statusLabelResId = R.string.sync_status_starting,
                isStartEnabled = false,
                isStopEnabled = false,
                pin = null,
                baseUrl = null,
                serviceName = null,
                errorMessage = null
            )
            is SyncSessionState.Active -> current.copy(
                statusLabelResId = R.string.sync_status_active,
                isStartEnabled = false,
                isStopEnabled = true,
                pin = state.pin,
                baseUrl = state.baseUrl,
                serviceName = state.serviceName,
                errorMessage = null
            )
            SyncSessionState.Stopping -> current.copy(
                statusLabelResId = R.string.sync_status_stopping,
                isStartEnabled = false,
                isStopEnabled = false,
                pin = null,
                baseUrl = null,
                serviceName = null,
                errorMessage = null
            )
            is SyncSessionState.Error -> current.copy(
                statusLabelResId = R.string.sync_status_error,
                isStartEnabled = true,
                isStopEnabled = false,
                pin = null,
                baseUrl = null,
                serviceName = null,
                errorMessage = state.message
            )
        }
    }

    private data class SettingsCaptureSummary(
        val readTodayCount: Int,
        val notUnderstoodTodayCount: Int,
        val toCheckCount: Int,
        val lastAlertAtEpochMs: Long?
    )
}
