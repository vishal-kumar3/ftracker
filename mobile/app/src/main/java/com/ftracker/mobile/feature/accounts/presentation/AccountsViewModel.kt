package com.ftracker.mobile.feature.accounts.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.AccountCreateRequest
import com.ftracker.mobile.feature.accounts.domain.AccountListItem
import com.ftracker.mobile.feature.accounts.domain.AccountMetrics
import com.ftracker.mobile.feature.accounts.domain.CardMergeResult
import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import com.ftracker.mobile.feature.accounts.domain.CombinedRewards
import com.ftracker.mobile.feature.accounts.domain.DueTimeline
import com.ftracker.mobile.feature.accounts.domain.RewardsSummary
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import java.util.UUID

class AccountsViewModel(
    application: Application
) : AndroidViewModel(application) {
    private val accountRepository: AccountRepository =
        (application as FtrackerApplication).accountRepository
    private val _uiState: MutableStateFlow<AccountsUiState> = MutableStateFlow(AccountsUiState())
    val uiState: StateFlow<AccountsUiState> = _uiState.asStateFlow()
    private val mutableEffects: MutableSharedFlow<AccountsEffect> = MutableSharedFlow()
    val effects: SharedFlow<AccountsEffect> = mutableEffects.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(
                accountRepository.observeAccounts(),
                accountRepository.observeStatements(),
                accountRepository.observeActiveTransactions(),
                accountRepository.observeRewardEntries(),
                accountRepository.observeLinkedStatementSums()
            ) { accounts, statements, transactions, rewardEntries, linkedSums ->
                val rows: List<AccountListItem> = accounts.map { account ->
                    AccountListItem(
                        account = account,
                        metrics = AccountMetrics.forAccount(account, statements, transactions)
                    )
                }
                val dueGroups = DueTimeline.build(
                    statements = statements,
                    accounts = accounts,
                    nowEpochMs = System.currentTimeMillis()
                )
                val nowEpochMs: Long = System.currentTimeMillis()
                val month: SpendPeriod = SpendPeriod.currentMonth(nowEpochMs)
                val liveCreditCards: List<AccountEntity> = accounts.filter { a ->
                    a.kind == "CREDIT_CARD" && a.isApproved && !a.isArchived && a.deletedAtEpochMs == null
                }
                val combined: CombinedRewards = RewardsSummary.combine(
                    liveCreditCards.map { a ->
                        RewardsSummary.forCard(
                            a, rewardEntries, transactions, month.startEpochMs, month.endEpochMs, nowEpochMs
                        )
                    }
                )
                val hasRewardSetup: Boolean = liveCreditCards.any { a ->
                    a.rewardBaseBps != null || a.pointValueMilliRupees != null
                }
                AccountsUiState(
                    accounts = rows,
                    dueGroups = dueGroups,
                    combinedRewards = combined.takeIf { c: CombinedRewards ->
                        c.returnRateBps != null && (hasRewardSetup || c.cashbackMinor + c.earnedValueMinor > 0L)
                    },
                    linkedRepaymentMinorByStatement = linkedSums
                )
            }.flowOn(Dispatchers.Default).collect { state ->
                _uiState.value = state
            }
        }
    }

    fun onEvent(event: AccountsEvent): Unit {
        when (event) {
            is AccountsEvent.MergeCard -> viewModelScope.launch {
                mutableEffects.emit(when (val result = accountRepository.mergeCard(event.source, event.target)) {
                    CardMergeResult.Merged -> AccountsEffect.ShowMessage(R.string.card_merge_done)
                    CardMergeResult.Ineligible -> AccountsEffect.ShowMessage(R.string.card_merge_unavailable)
                    is CardMergeResult.Overlap -> AccountsEffect.MergeConflict(result.periodEndEpochMs)
                })
            }
            is AccountsEvent.SaveAccount -> viewModelScope.launch {
                val applied: Boolean = accountRepository.updateAccount(
                    accountId = event.accountId,
                    displayName = event.displayName,
                    kind = event.kind,
                    bankCode = event.bankCode,
                    lastDigits = event.lastDigits,
                    creditLimitMinor = event.creditLimitMinor,
                    rewardBaseBps = event.rewardBaseBps,
                    isArchived = event.isArchived,
                    isApproved = event.isApproved,
                    statementDay = event.statementDay,
                    colorHex = event.colorHex
                )
                if (applied && event.utilizationTargetPercent != null && event.kind == "CREDIT_CARD") {
                    accountRepository.setUtilizationTarget(event.accountId, event.utilizationTargetPercent)
                }
                if (!applied) {
                    mutableEffects.emit(
                        AccountsEffect.ShowMessage(R.string.edit_account_identity_conflict)
                    )
                }
            }
            is AccountsEvent.CreateAccount -> viewModelScope.launch {
                val accountId: String = UUID.randomUUID().toString()
                accountRepository.createAccount(
                    AccountCreateRequest(
                        id = accountId,
                        displayName = event.displayName,
                        kind = event.kind,
                        bankCode = event.bankCode,
                        lastDigits = event.lastDigits,
                        creditLimitMinor = event.creditLimitMinor,
                        rewardBaseBps = event.rewardBaseBps,
                        isApproved = true,
                        statementDay = event.statementDay,
                        colorHex = event.colorHex
                    )
                )
                if (event.utilizationTargetPercent != null && event.kind == "CREDIT_CARD") {
                    accountRepository.setUtilizationTarget(accountId, event.utilizationTargetPercent)
                }
            }
            is AccountsEvent.ApproveAccount -> viewModelScope.launch {
                accountRepository.updateAccount(
                    accountId = event.accountId,
                    displayName = event.displayName,
                    kind = event.kind,
                    lastDigits = event.lastDigits,
                    creditLimitMinor = event.creditLimitMinor,
                    rewardBaseBps = event.rewardBaseBps,
                    isArchived = false,
                    isApproved = true,
                    colorHex = event.colorHex
                )
            }
            is AccountsEvent.RejectAccount -> viewModelScope.launch {
                accountRepository.rejectAccount(event.accountId)
            }
            is AccountsEvent.MarkStatementPaid -> viewModelScope.launch {
                accountRepository.markStatementPaid(event.statementId)?.let { previous ->
                    mutableEffects.emit(AccountsEffect.StatementMarkedPaid(previous))
                }
            }
            is AccountsEvent.UndoMarkPaid -> viewModelScope.launch {
                accountRepository.restoreStatementPayment(event.previous)
            }
            is AccountsEvent.ReopenStatement -> viewModelScope.launch {
                accountRepository.reopenStatement(event.statementId)
            }
            else -> Unit
        }
    }
}
