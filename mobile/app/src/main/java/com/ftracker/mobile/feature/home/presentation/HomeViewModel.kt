package com.ftracker.mobile.feature.home.presentation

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

class HomeViewModel(
    application: Application
) : AndroidViewModel(application) {
    private val repository: TransactionInboxRepository =
        (application as FtrackerApplication).transactionInboxRepository
    private val mutableUiState: MutableStateFlow<HomeUiState> = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = mutableUiState.asStateFlow()
    private val mutableEffects: MutableSharedFlow<HomeEffect> = MutableSharedFlow()
    val effects: SharedFlow<HomeEffect> = mutableEffects.asSharedFlow()

    init {
        refreshListenerStatus()
        viewModelScope.launch {
            repository.observeInbox().collect { items ->
                val pendingCount: Int = items.count { item ->
                    item.hasParsedTransaction && !item.isReviewed
                }
                mutableUiState.update { currentState ->
                    currentState.copy(
                        pendingCount = pendingCount,
                        recentItems = items.take(RECENT_LIMIT)
                    )
                }
            }
        }
    }

    fun onEvent(event: HomeEvent): Unit {
        when (event) {
            HomeEvent.RefreshListenerStatus -> refreshListenerStatus()
            HomeEvent.OpenListenerSettings -> viewModelScope.launch {
                mutableEffects.emit(
                    HomeEffect.OpenIntent(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                )
            }
            HomeEvent.OpenInbox -> viewModelScope.launch {
                mutableEffects.emit(HomeEffect.NavigateToInbox)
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

    private companion object {
        private const val RECENT_LIMIT: Int = 5
    }
}
