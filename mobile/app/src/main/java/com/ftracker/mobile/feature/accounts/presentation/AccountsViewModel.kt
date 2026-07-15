package com.ftracker.mobile.feature.accounts.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.feature.accounts.domain.AccountCreateRequest
import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

class AccountsViewModel(
    application: Application
) : AndroidViewModel(application) {
    private val accountRepository: AccountRepository =
        (application as FtrackerApplication).accountRepository
    private val _uiState: MutableStateFlow<AccountsUiState> = MutableStateFlow(AccountsUiState())
    val uiState: StateFlow<AccountsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            accountRepository.observeAccounts().collect { accounts ->
                _uiState.update { state -> state.copy(accounts = accounts) }
            }
        }
    }

    fun onEvent(event: AccountsEvent): Unit {
        when (event) {
            is AccountsEvent.SaveAccount -> viewModelScope.launch {
                accountRepository.updateAccount(
                    accountId = event.accountId,
                    displayName = event.displayName,
                    creditLimitMinor = event.creditLimitMinor,
                    rewardBaseBps = event.rewardBaseBps,
                    rewardCategoryJson = null,
                    colorHex = null,
                    isArchived = event.isArchived,
                    isApproved = event.isApproved
                )
            }
            is AccountsEvent.CreateAccount -> viewModelScope.launch {
                accountRepository.createAccount(
                    AccountCreateRequest(
                        id = UUID.randomUUID().toString(),
                        displayName = event.displayName,
                        kind = event.kind,
                        bankCode = event.bankCode,
                        lastDigits = event.lastDigits,
                        creditLimitMinor = event.creditLimitMinor,
                        rewardBaseBps = event.rewardBaseBps,
                        isApproved = true
                    )
                )
            }
            is AccountsEvent.ApproveAccount -> viewModelScope.launch {
                accountRepository.updateAccount(
                    accountId = event.accountId,
                    displayName = event.displayName,
                    creditLimitMinor = event.creditLimitMinor,
                    rewardBaseBps = event.rewardBaseBps,
                    rewardCategoryJson = null,
                    colorHex = null,
                    isArchived = false,
                    isApproved = true
                )
            }
            is AccountsEvent.RejectAccount -> viewModelScope.launch {
                accountRepository.rejectAccount(event.accountId)
            }
        }
    }
}
