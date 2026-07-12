package com.ftracker.mobile.feature.notifications.presentation

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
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
    private val repository: TransactionInboxRepository =
        (application as FtrackerApplication).transactionInboxRepository
    private val mutableUiState: MutableStateFlow<NotificationsUiState> = MutableStateFlow(
        NotificationsUiState()
    )
    val uiState: StateFlow<NotificationsUiState> = mutableUiState.asStateFlow()
    private val mutableEffects: MutableSharedFlow<Intent> = MutableSharedFlow()
    val effects: SharedFlow<Intent> = mutableEffects.asSharedFlow()

    init {
        refreshListenerStatus()
        viewModelScope.launch {
            repository.observeInbox().collect { items ->
                mutableUiState.update { currentState ->
                    currentState.copy(items = items)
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
            is NotificationsEvent.Approve -> viewModelScope.launch {
                repository.approve(event.transactionId)
            }
            is NotificationsEvent.EditAndApprove -> viewModelScope.launch {
                repository.editAndApprove(event.update)
            }
            is NotificationsEvent.Reject -> viewModelScope.launch {
                repository.reject(event.transactionId)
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
