package com.ftracker.mobile.feature.home.presentation

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.DueTimeline
import com.ftracker.mobile.feature.accounts.domain.DueTimelineGroup
import com.ftracker.mobile.feature.accounts.domain.DueTimelineItem
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetStore
import com.ftracker.mobile.feature.home.domain.PeriodSpend
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class HomeViewModel(
    application: Application
) : AndroidViewModel(application) {
    private val repository: TransactionInboxRepository =
        (application as FtrackerApplication).transactionInboxRepository
    private val accountRepository =
        (application as FtrackerApplication).accountRepository
    private val budgetStore: CategoryBudgetStore =
        (application as FtrackerApplication).categoryBudgetStore
    private val categoryStore = (application as FtrackerApplication).categoryStore
    private val mutableUiState: MutableStateFlow<HomeUiState> = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = mutableUiState.asStateFlow()
    private val mutableEffects: MutableSharedFlow<HomeEffect> = MutableSharedFlow()
    val effects: SharedFlow<HomeEffect> = mutableEffects.asSharedFlow()

    init {
        refreshListenerStatus()
        viewModelScope.launch {
            combine(
                repository.observeInbox(),
                accountRepository.observeAccounts(),
                accountRepository.observeStatements(),
                accountRepository.observeActiveTransactions(),
                budgetStore.observeBudgets()
            ) { items, accounts, statements, transactions, budgets ->
                val pendingCount: Int = items.count { item ->
                    item.hasParsedTransaction && !item.isReviewed
                }
                val approvedAccountIds: Set<String> = accounts
                    .asSequence()
                    .filter { account -> account.isApproved }
                    .map { account -> account.id }
                    .toSet()
                val recentItems: List<TransactionInboxItem> = items
                    .filter { item ->
                        item.hasParsedTransaction && (
                            item.isReviewed ||
                                (
                                    item.accountId != null &&
                                        item.accountId in approvedAccountIds
                                    )
                            )
                    }
                    .take(RECENT_LIMIT)
                val dueGroups: List<DueTimelineGroup> = DueTimeline.build(
                    statements = statements,
                    accounts = accounts,
                    nowEpochMs = System.currentTimeMillis()
                )
                val dueAttentionCount: Int = DueTimeline.countNeedsAttention(dueGroups)
                val nextOpen: DueTimelineItem? = DueTimeline.nextOpenItem(dueGroups)
                val nextDue: HomeNextDue? = nextOpen?.account?.let { account ->
                    HomeNextDue(
                        accountDisplayName = account.displayName,
                        outstandingMinor = nextOpen.outstandingMinor,
                        dueDateEpochMs = nextOpen.statement.dueDateEpochMs,
                        currencyCode = account.currencyCode
                    )
                }
                val editableAccounts = accounts.filter { account -> !account.isArchived }
                val budgetTotalMinor: Long = budgets.sumOf { row -> row.amountMinor }
                val periodSpend = PeriodSpend.forCurrentMonth(
                    transactions = transactions,
                    accounts = accounts,
                    statements = statements,
                    budgetTotalMinor = budgetTotalMinor,
                    nowEpochMs = System.currentTimeMillis()
                )
                HomeCombineResult(
                    pendingCount = pendingCount,
                    recentItems = recentItems,
                    dueAttentionCount = dueAttentionCount,
                    nextDue = nextDue,
                    accounts = editableAccounts,
                    periodSpend = periodSpend
                )
            }.collect { result ->
                mutableUiState.update { currentState ->
                    currentState.copy(
                        pendingCount = result.pendingCount,
                        recentItems = result.recentItems,
                        dueAttentionCount = result.dueAttentionCount,
                        nextDue = result.nextDue,
                        accounts = result.accounts,
                        periodSpend = result.periodSpend
                    )
                }
            }
        }
        viewModelScope.launch {
            categoryStore.observeCategories().collect { categories ->
                mutableUiState.update { currentState ->
                    currentState.copy(categories = categories)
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
                mutableEffects.emit(HomeEffect.OpenInbox)
            }
            HomeEvent.OpenAccounts -> viewModelScope.launch {
                mutableEffects.emit(HomeEffect.OpenAccounts)
            }
            is HomeEvent.AddSpend -> viewModelScope.launch {
                runCatching { repository.createManual(event.create) }
                    .onSuccess {
                        mutableEffects.emit(HomeEffect.ShowMessage(R.string.home_spend_added))
                    }
                    .onFailure {
                        mutableEffects.emit(HomeEffect.ShowMessage(R.string.notification_action_failed))
                    }
            }
            is HomeEvent.EditAndApprove -> viewModelScope.launch {
                if (!repository.editAndApprove(event.update)) {
                    mutableEffects.emit(HomeEffect.ShowMessage(R.string.notification_action_failed))
                }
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

    private data class HomeCombineResult(
        val pendingCount: Int,
        val recentItems: List<TransactionInboxItem>,
        val dueAttentionCount: Int,
        val nextDue: HomeNextDue?,
        val accounts: List<AccountEntity>,
        val periodSpend: com.ftracker.mobile.feature.home.domain.PeriodSpendSummary
    )

    private companion object {
        private const val RECENT_LIMIT: Int = 5
    }
}
