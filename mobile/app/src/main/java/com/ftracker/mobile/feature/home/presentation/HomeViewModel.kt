package com.ftracker.mobile.feature.home.presentation

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.core.notifications.CaptureHeartbeat
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.DueTimeline
import com.ftracker.mobile.feature.accounts.domain.DueTimelineGroup
import com.ftracker.mobile.feature.accounts.domain.DueTimelineItem
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetStore
import com.ftracker.mobile.feature.home.domain.HomeLedgerItems
import com.ftracker.mobile.feature.home.domain.PeriodSpend
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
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
    private var ledgerSource: List<TransactionEntity> = emptyList()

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
                val nowEpochMs: Long = System.currentTimeMillis()
                val pendingCount: Int = items.count { item ->
                    item.hasParsedTransaction && !item.isReviewed
                }
                val dueGroups: List<DueTimelineGroup> = DueTimeline.build(
                    statements = statements,
                    accounts = accounts,
                    nowEpochMs = nowEpochMs
                )
                val dueAttentionCount: Int = DueTimeline.countNeedsAttention(dueGroups)
                val nextOpen: DueTimelineItem? = DueTimeline.nextOpenItem(dueGroups)
                val nextDue: HomeNextDue? = nextOpen?.account?.let { account ->
                    HomeNextDue(
                        accountDisplayName = account.displayName,
                        outstandingMinor = nextOpen.outstandingMinor,
                        dueDateEpochMs = nextOpen.statement.dueDateEpochMs,
                        currencyCode = account.currencyCode,
                        isOverdue = nextOpen.group == com.ftracker.mobile.feature.accounts.domain.DueGroupId.OVERDUE
                    )
                }
                val editableAccounts = accounts.filter { account -> !account.isArchived }
                val budgetTotalMinor: Long = budgets.sumOf { row -> row.amountMinor }
                val periodSpend = PeriodSpend.forCurrentMonth(
                    transactions = transactions,
                    accounts = accounts,
                    statements = statements,
                    budgetTotalMinor = budgetTotalMinor,
                    nowEpochMs = nowEpochMs
                )
                HomeCombineResult(
                    pendingCount = pendingCount,
                    transactions = transactions,
                    dueAttentionCount = dueAttentionCount,
                    nextDue = nextDue,
                    accounts = editableAccounts,
                    periodSpend = periodSpend,
                    nowEpochMs = nowEpochMs
                )
            }.collect { result ->
                ledgerSource = result.transactions
                mutableUiState.update { currentState ->
                    applyLedger(
                        currentState.copy(
                            pendingCount = result.pendingCount,
                            dueAttentionCount = result.dueAttentionCount,
                            nextDue = result.nextDue,
                            accounts = result.accounts,
                            periodSpend = result.periodSpend,
                            nowEpochMs = result.nowEpochMs
                        )
                    )
                }
            }
        }
        viewModelScope.launch {
            categoryStore.observeCategories().collect { categories ->
                mutableUiState.update { currentState ->
                    applyLedger(currentState.copy(categories = categories))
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
            is HomeEvent.LedgerQueryChanged -> mutableUiState.update { currentState ->
                applyLedger(currentState.copy(ledgerQuery = event.query))
            }
        }
    }

    private fun applyLedger(state: HomeUiState): HomeUiState {
        val labels: Map<String, String> = state.categories.associate { category ->
            category.id to category.label
        }
        val rows: List<TransactionInboxItem> = HomeLedgerItems.forCurrentMonth(
            transactions = ledgerSource,
            query = state.ledgerQuery,
            nowEpochMs = if (state.nowEpochMs > 0L) state.nowEpochMs else System.currentTimeMillis(),
            categoryLabels = labels
        ).map { row -> toLedgerItem(row, state.accounts) }
        return state.copy(ledgerItems = rows)
    }

    private fun toLedgerItem(
        row: TransactionEntity,
        accounts: List<AccountEntity>
    ): TransactionInboxItem {
        val type: TransactionType? = runCatching { TransactionType.valueOf(row.type) }.getOrNull()
        val channel: TransactionChannel? =
            runCatching { TransactionChannel.valueOf(row.channel) }.getOrNull()
        return TransactionInboxItem(
            alertId = row.sourceAlertId,
            transactionId = row.id,
            sourcePackage = "",
            title = row.merchantName.orEmpty(),
            text = "",
            postedAtEpochMs = row.occurredAtEpochMs,
            sourceBankCode = row.sourceBankCode,
            type = type,
            amountMinor = row.amountMinor,
            currencyCode = row.currencyCode,
            channel = channel,
            instrumentType = row.instrumentType,
            instrumentLastDigits = row.instrumentLastDigits,
            merchantName = row.merchantName,
            reference = row.reference,
            confidence = row.confidence,
            isReviewed = row.isReviewed,
            isPossibleDuplicate = row.possibleDuplicateOfId != null,
            hasParsedTransaction = true,
            categoryId = row.categoryId,
            accountId = row.accountId,
            accountDisplayName = row.accountId?.let { id ->
                accounts.firstOrNull { account -> account.id == id }?.displayName
            },
            transferCounterpartyAccountId = row.transferCounterpartyAccountId
        )
    }

    private fun refreshListenerStatus(): Unit {
        val application: Application = getApplication()
        val isEnabled: Boolean = NotificationManagerCompat
            .getEnabledListenerPackages(application)
            .contains(application.packageName)
        val isCaptureLikelyAlive: Boolean = CaptureHeartbeat.isLikelyAlive(
            enabledInSettings = isEnabled,
            connectedAtEpochMs = CaptureHeartbeat.connectedAtEpochMs(application),
            disconnectedAtEpochMs = CaptureHeartbeat.disconnectedAtEpochMs(application)
        )
        mutableUiState.update { currentState ->
            currentState.copy(
                isListenerEnabled = isEnabled,
                isCaptureLikelyAlive = isCaptureLikelyAlive
            )
        }
    }

    private data class HomeCombineResult(
        val pendingCount: Int,
        val transactions: List<TransactionEntity>,
        val dueAttentionCount: Int,
        val nextDue: HomeNextDue?,
        val accounts: List<AccountEntity>,
        val periodSpend: com.ftracker.mobile.feature.home.domain.PeriodSpendSummary,
        val nowEpochMs: Long
    )
}
