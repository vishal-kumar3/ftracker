package com.ftracker.mobile.feature.notifications.presentation

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.feature.notifications.domain.InboxVisibleItems
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets

class NotificationsViewModel(
    application: Application
) : AndroidViewModel(application) {
    private val repository: TransactionInboxRepository =
        (application as FtrackerApplication).transactionInboxRepository
    private val accountRepository = (application as FtrackerApplication).accountRepository
    private val mutableUiState: MutableStateFlow<NotificationsUiState> = MutableStateFlow(
        NotificationsUiState()
    )
    val uiState: StateFlow<NotificationsUiState> = mutableUiState.asStateFlow()
    private val mutableEffects: MutableSharedFlow<NotificationsEffect> = MutableSharedFlow()
    val effects: SharedFlow<NotificationsEffect> = mutableEffects.asSharedFlow()

    init {
        refreshListenerStatus()
        viewModelScope.launch {
            repository.observeInbox().collect { items ->
                mutableUiState.update { currentState ->
                    currentState.copy(items = InboxVisibleItems.from(items))
                }
            }
        }
        viewModelScope.launch {
            accountRepository.observeAccounts().collect { accounts ->
                mutableUiState.update { currentState ->
                    currentState.copy(accounts = accounts.filter { account -> !account.isArchived })
                }
            }
        }
    }

    fun onEvent(event: NotificationsEvent): Unit {
        when (event) {
            NotificationsEvent.RefreshListenerStatus -> refreshListenerStatus()
            NotificationsEvent.OpenListenerSettings -> viewModelScope.launch {
                mutableEffects.emit(
                    NotificationsEffect.OpenIntent(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                )
            }
            is NotificationsEvent.Approve -> viewModelScope.launch {
                if (repository.approve(event.transactionId)) {
                    mutableEffects.emit(
                        NotificationsEffect.OfferUndo(
                            messageResId = R.string.inbox_approved,
                            undo = InboxUndo.Approve(event.transactionId)
                        )
                    )
                } else {
                    mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.notification_action_failed))
                }
            }
            is NotificationsEvent.EditAndApprove -> viewModelScope.launch {
                if (repository.editAndApprove(event.update)) {
                    mutableEffects.emit(
                        NotificationsEffect.OfferUndo(
                            messageResId = R.string.inbox_approved,
                            undo = InboxUndo.Approve(event.update.transactionId)
                        )
                    )
                } else {
                    mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.notification_action_failed))
                }
            }
            is NotificationsEvent.Reject -> viewModelScope.launch {
                if (repository.reject(event.transactionId)) {
                    mutableEffects.emit(
                        NotificationsEffect.OfferUndo(
                            messageResId = R.string.inbox_rejected,
                            undo = InboxUndo.Reject(event.transactionId)
                        )
                    )
                } else {
                    mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.notification_action_failed))
                }
            }
            is NotificationsEvent.Dismiss -> viewModelScope.launch {
                if (repository.dismiss(event.alertId)) {
                    mutableEffects.emit(
                        NotificationsEffect.OfferUndo(
                            messageResId = R.string.inbox_dismissed,
                            undo = InboxUndo.Dismiss(event.alertId)
                        )
                    )
                } else {
                    mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.notification_action_failed))
                }
            }
            is NotificationsEvent.Undo -> viewModelScope.launch {
                val wasRestored: Boolean = when (val undo = event.undo) {
                    is InboxUndo.Approve -> repository.unapprove(undo.transactionId)
                    is InboxUndo.Reject -> repository.unreject(undo.transactionId)
                    is InboxUndo.Dismiss -> repository.undismiss(undo.alertId)
                }
                if (!wasRestored) {
                    mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.notification_action_failed))
                }
            }
            NotificationsEvent.ClearInbox -> viewModelScope.launch {
                repository.clearInbox()
            }
            is NotificationsEvent.ExportCsv -> exportCsv(
                uri = event.uri,
                includeUnmatchedAlerts = event.includeUnmatchedAlerts
            )
        }
    }

    private fun exportCsv(uri: Uri, includeUnmatchedAlerts: Boolean): Unit {
        viewModelScope.launch {
            mutableUiState.update { currentState -> currentState.copy(isExporting = true) }
            runCatching {
                withContext(Dispatchers.IO) {
                    val outputStream: OutputStream = getApplication<Application>()
                        .contentResolver
                        .openOutputStream(uri)
                        ?: error("Export destination could not be opened")
                    OutputStreamWriter(outputStream, StandardCharsets.UTF_8).buffered().use { writer ->
                        repository.exportLedgerCsv(
                            includeUnmatchedAlerts = includeUnmatchedAlerts,
                            writer = writer
                        )
                    }
                }
            }.onSuccess { rowCount ->
                mutableEffects.emit(
                    NotificationsEffect.ShowQuantityMessage(
                        messageResId = R.plurals.export_csv_success,
                        quantity = rowCount
                    )
                )
            }.onFailure {
                mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.export_csv_failed))
            }
            mutableUiState.update { currentState -> currentState.copy(isExporting = false) }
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
