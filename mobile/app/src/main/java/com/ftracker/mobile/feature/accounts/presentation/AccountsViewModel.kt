package com.ftracker.mobile.feature.accounts.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.feature.accounts.domain.AccountCreateRequest
import com.ftracker.mobile.feature.accounts.domain.AccountListItem
import com.ftracker.mobile.feature.accounts.domain.AccountMetrics
import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import com.ftracker.mobile.feature.accounts.domain.DueTimeline
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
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
            combine(
                accountRepository.observeAccounts(),
                accountRepository.observeStatements()
            ) { accounts, statements ->
                val rows: List<AccountListItem> = accounts.map { account ->
                    AccountListItem(
                        account = account,
                        metrics = AccountMetrics.forAccount(account, statements)
                    )
                }
                val dueGroups = DueTimeline.build(
                    statements = statements,
                    accounts = accounts,
                    nowEpochMs = System.currentTimeMillis()
                )
                AccountsUiState(accounts = rows, dueGroups = dueGroups)
            }.collect { state ->
                _uiState.value = state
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
            is AccountsEvent.MarkStatementPaid -> viewModelScope.launch {
                accountRepository.markStatementPaid(event.statementId)
            }
            is AccountsEvent.ReopenStatement -> viewModelScope.launch {
                accountRepository.reopenStatement(event.statementId)
            }
        }
    }
}
