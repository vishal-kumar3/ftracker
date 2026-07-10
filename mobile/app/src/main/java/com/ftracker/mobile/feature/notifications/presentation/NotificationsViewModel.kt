package com.ftracker.mobile.feature.notifications.presentation

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.core.notifications.NotificationEventBus
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class NotificationsViewModel(
    application: Application
) : AndroidViewModel(application) {
    private val mutableUiState: MutableStateFlow<NotificationsUiState> = MutableStateFlow(
        NotificationsUiState()
    )
    val uiState: StateFlow<NotificationsUiState> = mutableUiState.asStateFlow()
    private val mutableEffects: MutableSharedFlow<Intent> = MutableSharedFlow()
    val effects: SharedFlow<Intent> = mutableEffects.asSharedFlow()

    init {
        refreshListenerStatus()
        viewModelScope.launch {
            NotificationEventBus.events.collect { notification ->
                mutableUiState.update { currentState ->
                    currentState.copy(items = listOf(notification) + currentState.items)
                }
            }
        }
    }

    fun onEvent(event: NotificationsEvent): Unit {
        when (event) {
            NotificationsEvent.RefreshListenerStatus -> refreshListenerStatus()
            NotificationsEvent.OpenListenerSettings -> viewModelScope.launch {
                mutableEffects.emit(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            NotificationsEvent.ClearItems -> mutableUiState.update { currentState ->
                currentState.copy(items = emptyList())
            }
        }
    }

    private fun refreshListenerStatus(): Unit {
        val isEnabled: Boolean = NotificationManagerCompat
            .getEnabledListenerPackages(getApplication())
            .contains(getApplication<Application>().packageName)
        mutableUiState.update { currentState ->
            currentState.copy(isListenerEnabled = isEnabled)
        }
    }
}
