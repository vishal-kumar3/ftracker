package com.ftracker.mobile.feature.home.presentation

import com.ftracker.mobile.feature.insights.domain.ComparisonBasis
import com.ftracker.mobile.feature.transactions.domain.DeleteSyncUpdate
import com.ftracker.mobile.feature.transactions.presentation.LedgerItems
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
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetRow
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetStore
import com.ftracker.mobile.feature.home.domain.HomeDigest
import com.ftracker.mobile.feature.home.domain.HomeLedgerItems
import com.ftracker.mobile.feature.home.domain.PeriodSpend
import com.ftracker.mobile.feature.insights.data.SpendChoicePreferences
import com.ftracker.mobile.feature.accounts.domain.AccountStatementDay
import com.ftracker.mobile.feature.insights.domain.CardCycleRow
import com.ftracker.mobile.feature.insights.domain.CardCycles
import com.ftracker.mobile.feature.insights.domain.EffectiveSpendChoice
import com.ftracker.mobile.feature.insights.domain.ResolvedSpendChoice
import com.ftracker.mobile.feature.insights.domain.Insight
import com.ftracker.mobile.feature.insights.domain.InsightStrip
import com.ftracker.mobile.feature.insights.domain.SpendBridge
import com.ftracker.mobile.feature.transactions.domain.AnnotationsSyncUpdate
import com.ftracker.mobile.feature.transactions.domain.CategorySyncUpdate
import com.ftracker.mobile.feature.transactions.domain.SyncMutationResult
import com.ftracker.mobile.feature.insights.domain.SpendChoice
import com.ftracker.mobile.feature.insights.domain.SpendComparison
import com.ftracker.mobile.feature.insights.domain.SpendComparisonResult
import com.ftracker.mobile.feature.insights.domain.SpendLabels
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.insights.domain.SpendScope
import java.util.Locale
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import android.os.PowerManager
import com.ftracker.mobile.feature.home.data.TodayIdLog
import com.ftracker.mobile.feature.home.domain.RepeatStreak
import com.ftracker.mobile.feature.settings.AutoFilePreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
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
    private val choicePreferences: SpendChoicePreferences = SpendChoicePreferences(application)
    private val choiceFlow: MutableStateFlow<SpendChoice> = MutableStateFlow(choicePreferences.get())

    private val autoFilePreferences: AutoFilePreferences = AutoFilePreferences(application)
    private val approvedTodayLog: TodayIdLog = TodayIdLog(application, TodayIdLog.APPROVED_PREFS)
    private val dayStartFlow: MutableStateFlow<Long> = MutableStateFlow(0L)

    init {
        refreshListenerStatus()
        refreshPhoneState()
        @OptIn(ExperimentalCoroutinesApi::class)
        viewModelScope.launch {
            dayStartFlow.flatMapLatest { dayStart -> repository.observeRemovedCount(dayStart) }
                .collect { count ->
                    mutableUiState.update { currentState -> currentState.copy(removedTodayCount = count) }
                }
        }
        viewModelScope.launch {
            combine(
                combine(
                repository.observePendingInbox(),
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
                val dueTimelineItems: List<DueTimelineItem> = dueGroups
                    .filter { group -> group.id != com.ftracker.mobile.feature.accounts.domain.DueGroupId.PAID }
                    .flatMap { group -> group.items }
                val mostUrgentAccountId: String? = DueTimeline.mostUrgentAccountId(statements, nowEpochMs)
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
                HomeCombineResult(
                    pendingCount = pendingCount,
                    transactions = HomeDigest.withoutDiscarded(
                        transactions,
                        items.mapNotNull { item -> item.transactionId }.toSet()
                    ),
                    statements = statements,
                    allAccounts = accounts,
                    budgetTotalMinor = budgetTotalMinor,
                    budgets = budgets,
                    dueAttentionCount = dueAttentionCount,
                    nextDue = nextDue,
                    dueTimelineItems = dueTimelineItems,
                    mostUrgentAccountId = mostUrgentAccountId,
                    accounts = editableAccounts,
                    nowEpochMs = nowEpochMs
                )
                },
                choiceFlow
            ) { base, choice ->
                val effective: EffectiveSpendChoice = choice.effective(base.allAccounts, base.statements)
                val active: SpendChoice = effective.choice
                val resolved: ResolvedSpendChoice = active.resolve(base.nowEpochMs, effective.statementDay)
                val comparison: SpendComparisonResult = SpendComparison.compare(
                    rows = base.transactions,
                    accounts = base.allAccounts,
                    scope = active.scope,
                    current = resolved.period,
                    comparison = resolved.basis,
                    nowEpochMs = base.nowEpochMs,
                    sameDayToDate = active.sameDayToDate,
                    hideInvestments = active.hideInvestments
                )
                val labelDate = SpendPeriod.istDate(base.nowEpochMs)
                val scopeName: String? = when (val scope: SpendScope = active.scope) {
                    is SpendScope.Account -> effective.account?.displayName
                    is SpendScope.Selected -> getApplication<Application>().getString(
                        R.string.home_compare_scope_selected, scope.accountIds.size
                    )
                    SpendScope.Combined -> null
                }
                val periodSpend = PeriodSpend.forPeriod(
                    transactions = base.transactions,
                    accounts = base.allAccounts,
                    statements = base.statements,
                    spendMinor = PeriodSpend.fullPeriodSpendMinor(
                        base.transactions, base.allAccounts, resolved.period, active.scope, active.hideInvestments
                    ),
                    monthlyBudgetMinor = base.budgetTotalMinor,
                    period = resolved.period,
                    label = SpendLabels.period(
                        resolved.period,
                        labelDate,
                        Locale.getDefault(),
                        ResSpendLabelText(getApplication<Application>().resources),
                        scopeName
                    ),
                    scope = active.scope,
                    scopeAccount = effective.account
                )
                val bridge: SpendBridge = SpendBridge.compute(
                    base.transactions, base.allAccounts, active.scope,
                    resolved.period.startEpochMs, resolved.period.endEpochMs, active.hideInvestments
                )
                val insights: List<Insight> = InsightStrip.pick(
                    base.transactions, base.allAccounts, active.scope, resolved.period, comparison, bridge,
                    base.nowEpochMs, active.hideInvestments, base.budgets, base.statements,
                    comparisonPeriods = when (val basis: ComparisonBasis = resolved.basis) {
                        is ComparisonBasis.Single -> listOf(basis.period)
                        is ComparisonBasis.Average -> basis.periods
                    }
                )
                val insightIds: Set<String> = insights.flatMap { insight -> insight.rowIds }.toSet()
                val isCombined: Boolean = active.scope == SpendScope.Combined
                val scopeAccounts: List<AccountEntity> = base.accounts.filter { account -> account.isApproved }
                base.copy(
                    periodSpend = periodSpend,
                    spendChoice = active,
                    resolvedChoice = resolved,
                    comparison = comparison,
                    bridge = bridge,
                    insights = insights,
                    insightRows = base.transactions.filter { row -> row.id in insightIds }.associateBy { row -> row.id },
                    scopeName = scopeName,
                    periodName = SpendLabels.period(
                        resolved.period,
                        labelDate,
                        Locale.getDefault(),
                        ResSpendLabelText(getApplication<Application>().resources)
                    ),
                    scopeAccounts = scopeAccounts,
                    statementDays = scopeAccounts.mapNotNull { account ->
                        AccountStatementDay.resolve(account, base.statements)?.let { day: Int -> account.id to day }
                    }.toMap(),
                    cardCycles = if (isCombined) {
                        CardCycles.rows(base.allAccounts, base.statements, base.transactions, base.nowEpochMs)
                    } else {
                        emptyList()
                    },
                    accountSpendMinor = base.accounts
                        .filter { account -> account.isApproved && !account.isArchived }
                        .associate { account ->
                            account.id to PeriodSpend.fullPeriodSpendMinor(
                                transactions = base.transactions,
                                accounts = base.allAccounts,
                                period = resolved.period,
                                scope = SpendScope.Account(account.id),
                                hideInvestments = active.hideInvestments
                            )
                        },
                    cyclelessCards = if (isCombined) {
                        CardCycles.withoutStatementDay(base.allAccounts, base.statements)
                    } else {
                        emptyList()
                    },
                    digest = HomeDigest.compute(
                        base.transactions, base.allAccounts, base.statements, active.scope, resolved.period,
                        bridge, base.nowEpochMs, active.hideInvestments
                    ),
                    repeatStreak = RepeatStreak.longest(base.transactions)
                )
            }.flowOn(Dispatchers.Default).collect { result ->
                ledgerSource = result.transactions
                mutableUiState.update { currentState ->
                    applyLedger(
                        currentState.copy(
                            pendingCount = result.pendingCount,
                            dueAttentionCount = result.dueAttentionCount,
                            nextDue = result.nextDue,
                            accounts = result.accounts,
                            categoryBudgets = result.budgets,
                            dueTimelineItems = result.dueTimelineItems,
                            mostUrgentAccountId = result.mostUrgentAccountId,
                            accountSpendMinor = result.accountSpendMinor,
                            periodSpend = result.periodSpend,
                            nowEpochMs = result.nowEpochMs,
                            spendChoice = result.spendChoice,
                            resolvedChoice = result.resolvedChoice,
                            comparison = result.comparison,
                            bridge = result.bridge,
                            insights = result.insights,
                            insightRows = result.insightRows,
                            scopeName = result.scopeName,
                            periodName = result.periodName,
                            scopeAccounts = result.scopeAccounts,
                            statementDays = result.statementDays,
                            cardCycles = result.cardCycles,
                            cyclelessCards = result.cyclelessCards,
                            digest = result.digest,
                            approvedTodayCount = approvedTodayCount(),
                            repeatStreak = result.repeatStreak,
                            hasTransactions = result.transactions.isNotEmpty()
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
            HomeEvent.RefreshListenerStatus -> {
                refreshListenerStatus()
                refreshPhoneState()
            }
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
            is HomeEvent.SetSpendChoice -> {
                choicePreferences.set(event.choice)
                choiceFlow.value = event.choice
            }
            is HomeEvent.SetTags -> viewModelScope.launch {
                val result = repository.updateAnnotationsIfNewer(
                    AnnotationsSyncUpdate(event.transactionId, event.note, event.tags, System.currentTimeMillis())
                )
                emitSaved(result, event.messageResId, event.undo)
            }
            is HomeEvent.SetCategory -> viewModelScope.launch {
                val result = repository.updateCategoryIfNewer(
                    CategorySyncUpdate(event.transactionId, event.categoryId, System.currentTimeMillis())
                )
                emitSaved(result, event.messageResId, event.undo)
            }
            is HomeEvent.DeleteTransaction -> viewModelScope.launch {
                val result = repository.softDeleteIfNewer(
                    DeleteSyncUpdate(event.transactionId, System.currentTimeMillis())
                )
                emitSaved(result, R.string.transaction_deleted, HomeEvent.RestoreTransaction(event.transactionId))
            }
            is HomeEvent.RestoreTransaction -> viewModelScope.launch {
                if (!repository.restoreDeleted(event.transactionId)) {
                    mutableEffects.emit(HomeEffect.ShowMessage(R.string.notification_action_failed))
                }
            }
            is HomeEvent.LedgerQueryChanged -> mutableUiState.update { currentState ->
                applyLedger(currentState.copy(ledgerQuery = event.query))
            }
            is HomeEvent.SetAutoApprove -> {
                autoFilePreferences.setFamiliarAutoFileEnabled(event.isEnabled)
                mutableUiState.update { currentState ->
                    currentState.copy(isAutoApproveEnabled = event.isEnabled)
                }
                if (event.isEnabled) {
                    viewModelScope.launch {
                        mutableEffects.emit(
                            HomeEffect.ShowUndo(R.string.home_auto_approve_on, HomeEvent.SetAutoApprove(false))
                        )
                    }
                }
            }
        }
    }

    /** Re-reads what other screens can change without touching the database. */
    private fun refreshPhoneState(): Unit {
        val application: Application = getApplication()
        dayStartFlow.value = SpendPeriod.istDate(System.currentTimeMillis())
            .atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()
        val isBatteryUnrestricted: Boolean = application.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(application.packageName) ?: false
        mutableUiState.update { currentState ->
            currentState.copy(
                approvedTodayCount = approvedTodayCount(),
                isAutoApproveEnabled = autoFilePreferences.isFamiliarAutoFileEnabled(),
                isBatteryUnrestricted = isBatteryUnrestricted
            )
        }
    }

    private fun approvedTodayCount(): Int {
        val ids: Set<String> = approvedTodayLog.idsToday()
        return ledgerSource.count { row -> row.isReviewed && row.id in ids }
    }

    private suspend fun emitSaved(result: SyncMutationResult, messageResId: Int, undo: HomeEvent?): Unit {
        mutableEffects.emit(
            when {
                result !is SyncMutationResult.Applied -> HomeEffect.ShowMessage(R.string.notification_action_failed)
                undo == null -> HomeEffect.ShowMessage(messageResId)
                else -> HomeEffect.ShowUndo(messageResId, undo)
            }
        )
    }

    private fun applyLedger(state: HomeUiState): HomeUiState {
        val labels: Map<String, String> = state.categories.associate { category ->
            category.id to category.label
        }
        val nowEpochMs: Long = if (state.nowEpochMs > 0L) state.nowEpochMs else System.currentTimeMillis()
        val period: SpendPeriod = state.resolvedChoice?.period ?: SpendPeriod.currentMonth(nowEpochMs)
        val scope: SpendScope = state.spendChoice.scope
        val rows: List<TransactionInboxItem> = HomeLedgerItems.forPeriod(
            transactions = ledgerSource.filter { row -> scope.includes(row, state.accounts) },
            query = state.ledgerQuery,
            startMs = period.startEpochMs,
            endMs = period.endEpochMs,
            categoryLabels = labels
        ).map { row -> toLedgerItem(row, state.accounts) }
        return state.copy(ledgerItems = rows)
    }

    private fun toLedgerItem(
        row: TransactionEntity,
        accounts: List<AccountEntity>
    ): TransactionInboxItem = LedgerItems.fromEntity(row, accounts)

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
        val statements: List<com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity>,
        val allAccounts: List<AccountEntity>,
        val budgetTotalMinor: Long,
        val budgets: List<CategoryBudgetRow> = emptyList(),
        val dueAttentionCount: Int,
        val nextDue: HomeNextDue?,
        val dueTimelineItems: List<DueTimelineItem> = emptyList(),
        val mostUrgentAccountId: String? = null,
        val accounts: List<AccountEntity>,
        val nowEpochMs: Long,
        val periodSpend: com.ftracker.mobile.feature.home.domain.PeriodSpendSummary? = null,
        val spendChoice: SpendChoice = SpendChoice(),
        val bridge: SpendBridge? = null,
        val insights: List<Insight> = emptyList(),
        val insightRows: Map<String, TransactionEntity> = emptyMap(),
        val resolvedChoice: ResolvedSpendChoice? = null,
        val comparison: SpendComparisonResult? = null,
        val scopeName: String? = null,
        val periodName: String = "",
        val scopeAccounts: List<AccountEntity> = emptyList(),
        val statementDays: Map<String, Int> = emptyMap(),
        val cardCycles: List<CardCycleRow> = emptyList(),
        val accountSpendMinor: Map<String, Long> = emptyMap(),
        val cyclelessCards: List<AccountEntity> = emptyList(),
        val digest: HomeDigest = HomeDigest(),
        val repeatStreak: RepeatStreak? = null
    )
}
