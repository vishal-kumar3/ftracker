package com.ftracker.mobile.feature.accounts.presentation

import com.ftracker.mobile.feature.transactions.domain.SyncMutationResult
import com.ftracker.mobile.feature.transactions.domain.DeleteSyncUpdate
import com.ftracker.mobile.feature.transactions.domain.CategoryStore
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import kotlinx.coroutines.flow.update
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.feature.accounts.domain.AccountMetrics
import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import com.ftracker.mobile.feature.accounts.domain.AccountStatementDay
import com.ftracker.mobile.feature.accounts.domain.CardRewards
import com.ftracker.mobile.feature.accounts.domain.RewardsSummary
import com.ftracker.mobile.feature.accounts.domain.StatementSummaries
import com.ftracker.mobile.feature.accounts.data.local.StatementSummaryEntity
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class CardDetailViewModel(
    application: Application,
    savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {
    private val accountId: String = checkNotNull(savedStateHandle[ARG_ACCOUNT_ID])
    private val accountRepository: AccountRepository =
        (application as FtrackerApplication).accountRepository
    private val transactionRepository: TransactionInboxRepository =
        (application as FtrackerApplication).transactionInboxRepository
    private val categoryStore: CategoryStore = (application as FtrackerApplication).categoryStore
    private var allActivity: List<TransactionEntity> = emptyList()
    private var activityLimit: Int = ACTIVITY_PAGE
    private val mutableUiState: MutableStateFlow<CardDetailUiState> =
        MutableStateFlow(CardDetailUiState())
    val uiState: StateFlow<CardDetailUiState> = mutableUiState.asStateFlow()
    private val mutableEffects: MutableSharedFlow<AccountsEffect> = MutableSharedFlow()
    val effects: SharedFlow<AccountsEffect> = mutableEffects.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(
                accountRepository.observeAccounts(),
                accountRepository.observeStatements(),
                accountRepository.observeActiveTransactions(),
                accountRepository.observeRewardEntries(),
                accountRepository.observeStatementSummaries()
            ) { accounts, statements, transactions, rewardEntries, summaries ->
                val account = accounts.firstOrNull { row -> row.id == accountId }
                val metrics = account?.let { row ->
                    AccountMetrics.forAccount(row, statements, transactions)
                }
                allActivity = transactions
                    .filter { row -> row.accountId == accountId }
                    .sortedByDescending { row -> row.occurredAtEpochMs }
                val activity = allActivity.take(activityLimit)
                val accountStatements = statements
                    .filter { row ->
                        row.accountId == accountId && row.deletedAtEpochMs == null
                    }
                    .sortedByDescending { row -> row.dueDateEpochMs }
                val estimatedRewardsMtdMinor: Long = if (account == null) {
                    0L
                } else {
                    AccountMetrics.estimateRewardsMtd(
                        account = account,
                        transactions = transactions,
                        nowEpochMs = System.currentTimeMillis()
                    )
                }
                val nowEpochMs: Long = System.currentTimeMillis()
                // Approved cards only: the web shows the block on the same set.
                val isCard: Boolean = account?.kind == "CREDIT_CARD" && account.isApproved
                val statementDay: Int? = if (account != null && isCard) {
                    AccountStatementDay.resolve(account, statements)
                } else {
                    null
                }
                val cycle: SpendPeriod.CardCycle? = statementDay?.let { day: Int ->
                    SpendPeriod.currentCycle(day, nowEpochMs)
                }
                val period: SpendPeriod = cycle ?: SpendPeriod.currentMonth(nowEpochMs)
                val rewards: CardRewards? = if (account != null && isCard) {
                    RewardsSummary.forCard(
                        account, rewardEntries, transactions, period.startEpochMs, period.endEpochMs, nowEpochMs
                    )
                } else {
                    null
                }
                val lastStatement: StatementSummaryEntity? = if (account != null && isCard) {
                    StatementSummaries.latestFor(account.id, summaries)
                } else {
                    null
                }
                CardDetailUiState(
                    isReady = true,
                    account = account,
                    metrics = metrics,
                    activity = activity,
                    hasMoreActivity = allActivity.size > activity.size,
                    categories = mutableUiState.value.categories,
                    accounts = accounts,
                    statements = accountStatements,
                    estimatedRewardsMtdMinor = estimatedRewardsMtdMinor,
                    rewards = rewards,
                    rewardsCycle = cycle,
                    rewardEntries = rewardEntries.filter { row -> row.accountId == accountId }
                        .take(REWARD_ENTRY_LIMIT),
                    lastStatement = lastStatement,
                    lastStatementCost = lastStatement?.let { row: StatementSummaryEntity ->
                        StatementSummaries.costOf(row, account?.pointValueMilliRupees)
                    }
                )
            }.collect { state ->
                mutableUiState.value = state
            }
        }
        viewModelScope.launch {
            categoryStore.observeCategories().collect { categories ->
                mutableUiState.update { current -> current.copy(categories = categories) }
            }
        }
    }

    fun onEvent(event: AccountsEvent): Unit {
        when (event) {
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
                    statementDay = event.statementDay
                )
                if (!applied) {
                    mutableEffects.emit(
                        AccountsEffect.ShowMessage(R.string.edit_account_identity_conflict)
                    )
                }
            }
            is AccountsEvent.MarkStatementPaid -> viewModelScope.launch {
                accountRepository.markStatementPaid(event.statementId)
                mutableEffects.emit(AccountsEffect.StatementMarkedPaid(event.statementId))
            }
            is AccountsEvent.ReopenStatement -> viewModelScope.launch {
                accountRepository.reopenStatement(event.statementId)
            }
            is AccountsEvent.SetPointValue -> viewModelScope.launch {
                val ok: Boolean = runCatching {
                    accountRepository.setPointValue(accountId, event.pointValueMilliRupees)
                }.getOrDefault(false)
                if (!ok) {
                    mutableEffects.emit(AccountsEffect.ShowMessage(R.string.rewards_entry_save_failed))
                }
            }
            is AccountsEvent.SetUtilizationTarget -> viewModelScope.launch {
                val ok: Boolean = runCatching {
                    accountRepository.setUtilizationTarget(accountId, event.percent)
                }.getOrDefault(false)
                if (!ok) {
                    mutableEffects.emit(AccountsEffect.ShowMessage(R.string.notification_action_failed))
                }
            }
            is AccountsEvent.AddRewardEntry -> viewModelScope.launch {
                val saved: com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity? = runCatching {
                    accountRepository.addRewardEntry(
                        accountId, event.kind, event.points, event.occurredAtEpochMs, event.note
                    )
                }.getOrNull()
                if (saved == null) {
                    mutableEffects.emit(AccountsEffect.ShowMessage(R.string.rewards_entry_save_failed))
                }
            }
            is AccountsEvent.DeleteRewardEntry -> viewModelScope.launch {
                if (accountRepository.deleteRewardEntry(event.entryId)) {
                    mutableEffects.emit(AccountsEffect.RewardEntryDeleted(event.entryId))
                }
            }
            is AccountsEvent.RestoreRewardEntry -> viewModelScope.launch {
                accountRepository.restoreRewardEntry(event.entryId)
            }
            is AccountsEvent.EditActivityTransaction -> viewModelScope.launch {
                if (!transactionRepository.editAndApprove(event.update)) {
                    mutableEffects.emit(AccountsEffect.ShowMessage(R.string.notification_action_failed))
                }
            }
            is AccountsEvent.DeleteActivityTransaction -> viewModelScope.launch {
                val result: SyncMutationResult = transactionRepository.softDeleteIfNewer(
                    DeleteSyncUpdate(event.transactionId, System.currentTimeMillis())
                )
                mutableEffects.emit(
                    if (result is SyncMutationResult.Applied) {
                        AccountsEffect.ActivityTransactionDeleted(event.transactionId)
                    } else {
                        AccountsEffect.ShowMessage(R.string.notification_action_failed)
                    }
                )
            }
            is AccountsEvent.RestoreActivityTransaction -> viewModelScope.launch {
                if (!transactionRepository.restoreDeleted(event.transactionId)) {
                    mutableEffects.emit(AccountsEffect.ShowMessage(R.string.notification_action_failed))
                }
            }
            AccountsEvent.LoadMoreActivity -> {
                activityLimit += ACTIVITY_PAGE
                val activity: List<TransactionEntity> = allActivity.take(activityLimit)
                mutableUiState.update { current ->
                    current.copy(activity = activity, hasMoreActivity = allActivity.size > activity.size)
                }
            }
            else -> Unit
        }
    }

    companion object {
        const val ARG_ACCOUNT_ID: String = "accountId"
        private const val ACTIVITY_PAGE: Int = 50
        private const val REWARD_ENTRY_LIMIT: Int = 20
    }
}
