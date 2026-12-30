package com.ftracker.mobile.feature.onboarding.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.AccountApproval
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FirstRunUiState(
    val accounts: List<AccountEntity> = emptyList(),
    val selectedAccountIds: Set<String> = emptySet(),
    val errorAccountId: String? = null,
    val isSaving: Boolean = false,
    val isLoadingAccounts: Boolean = true
)

sealed interface FirstRunEvent {
    data object RefreshAccounts : FirstRunEvent
    data class ToggleAccount(val accountId: String, val isSelected: Boolean) : FirstRunEvent
    data class ApproveSelected(val creditLimitsMinor: Map<String, Long?>) : FirstRunEvent
    data class RejectAccount(val accountId: String) : FirstRunEvent
}

sealed interface FirstRunEffect {
    data object AccountsAdded : FirstRunEffect
    data class ShowMessage(val messageResId: Int) : FirstRunEffect
}

class FirstRunViewModel(application: Application) : AndroidViewModel(application) {
    private val accountRepository = (application as FtrackerApplication).accountRepository
    private val mutableUiState: MutableStateFlow<FirstRunUiState> = MutableStateFlow(FirstRunUiState())
    val uiState: StateFlow<FirstRunUiState> = mutableUiState.asStateFlow()
    private val mutableEffects: MutableSharedFlow<FirstRunEffect> = MutableSharedFlow()
    val effects: SharedFlow<FirstRunEffect> = mutableEffects.asSharedFlow()
    private var didSeedSelection: Boolean = false

    init {
        viewModelScope.launch {
            accountRepository.observeAccounts().collect { rows ->
                publishAccounts(rows)
            }
        }
    }

    fun onEvent(event: FirstRunEvent): Unit {
        when (event) {
            FirstRunEvent.RefreshAccounts -> viewModelScope.launch {
                mutableUiState.update { current -> current.copy(isLoadingAccounts = true) }
                publishAccounts(accountRepository.listActiveAccounts())
            }
            is FirstRunEvent.ToggleAccount -> mutableUiState.update { current ->
                val selected: MutableSet<String> = current.selectedAccountIds.toMutableSet()
                if (event.isSelected) {
                    selected.add(event.accountId)
                } else {
                    selected.remove(event.accountId)
                }
                current.copy(selectedAccountIds = selected, errorAccountId = null)
            }
            is FirstRunEvent.ApproveSelected -> viewModelScope.launch {
                approveSelected(event.creditLimitsMinor)
            }
            is FirstRunEvent.RejectAccount -> viewModelScope.launch {
                accountRepository.rejectAccount(event.accountId)
                mutableUiState.update { current ->
                    current.copy(
                        selectedAccountIds = current.selectedAccountIds - event.accountId,
                        errorAccountId = null
                    )
                }
            }
        }
    }

    private fun publishAccounts(rows: List<AccountEntity>): Unit {
        val candidates: List<AccountEntity> = rows.filter { account ->
            !account.isApproved && !account.isArchived && account.deletedAtEpochMs == null
        }
        mutableUiState.update { current ->
            val selected: Set<String> = if (didSeedSelection) {
                current.selectedAccountIds.intersect(candidates.map { it.id }.toSet())
            } else {
                didSeedSelection = true
                candidates.map { it.id }.toSet()
            }
            current.copy(
                accounts = candidates,
                selectedAccountIds = selected,
                errorAccountId = current.errorAccountId?.takeIf { id ->
                    candidates.any { account -> account.id == id }
                },
                isLoadingAccounts = false
            )
        }
    }

    private suspend fun approveSelected(creditLimitsMinor: Map<String, Long?>): Unit {
        val current: FirstRunUiState = mutableUiState.value
        if (current.isSaving) {
            return
        }
        val selected: List<AccountEntity> = current.accounts.filter { account ->
            account.id in current.selectedAccountIds
        }
        if (selected.isEmpty()) {
            mutableEffects.emit(FirstRunEffect.AccountsAdded)
            return
        }
        mutableUiState.update { state -> state.copy(isSaving = true, errorAccountId = null) }
        for (account: AccountEntity in selected) {
            val creditLimitMinor: Long? = if (account.id in creditLimitsMinor) {
                creditLimitsMinor[account.id]
            } else {
                account.creditLimitMinor
            }
            if (!AccountApproval.canApprove(account.kind, creditLimitMinor)) {
                mutableUiState.update { state -> state.copy(isSaving = false, errorAccountId = account.id) }
                return
            }
            val isUpdated: Boolean = accountRepository.updateAccount(
                accountId = account.id,
                displayName = account.displayName,
                kind = account.kind,
                bankCode = account.bankCode,
                lastDigits = account.lastDigits,
                creditLimitMinor = creditLimitMinor,
                rewardBaseBps = account.rewardBaseBps,
                isArchived = false,
                isApproved = true
            )
            if (!isUpdated) {
                mutableUiState.update { state -> state.copy(isSaving = false) }
                mutableEffects.emit(
                    FirstRunEffect.ShowMessage(
                        com.ftracker.mobile.R.string.phone_first_run_account_failed
                    )
                )
                return
            }
        }
        mutableUiState.update { state -> state.copy(isSaving = false) }
        mutableEffects.emit(FirstRunEffect.AccountsAdded)
    }
}
