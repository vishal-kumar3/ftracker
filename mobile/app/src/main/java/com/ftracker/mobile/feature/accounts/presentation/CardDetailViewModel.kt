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
import com.ftracker.mobile.feature.accounts.domain.CardMergeResult
import com.ftracker.mobile.feature.accounts.domain.CardPayment
import com.ftracker.mobile.feature.accounts.domain.CardRewards
import com.ftracker.mobile.feature.accounts.domain.HandPayment
import com.ftracker.mobile.feature.accounts.domain.RewardsSummary
import com.ftracker.mobile.feature.accounts.domain.StatementPaymentAllocation
import com.ftracker.mobile.feature.accounts.domain.StatementSlot
import com.ftracker.mobile.feature.accounts.domain.StatementSummaries
import com.ftracker.mobile.feature.accounts.data.local.StatementSummaryEntity
import com.ftracker.mobile.feature.insights.domain.SpendBreakdown
import com.ftracker.mobile.feature.insights.domain.SpendFilter
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.insights.domain.SpendScope
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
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
    private var accounts: List<com.ftracker.mobile.feature.accounts.data.local.AccountEntity> = emptyList()
    private var statements: List<com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity> = emptyList()
    private var transactions: List<TransactionEntity> = emptyList()
    private var rewardEntries: List<com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity> = emptyList()
    private var summaries: List<StatementSummaryEntity> = emptyList()
    private var handPayments: List<HandPayment> = emptyList()
    private var activityLimit: Int = ACTIVITY_PAGE
    private var selectedBillKey: String? = null
    private var hasLoadedSource: Boolean = false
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
                Source(accounts, statements, transactions, rewardEntries, summaries)
            }.collect { state ->
                accounts = state.accounts
                statements = state.statements
                transactions = state.transactions
                rewardEntries = state.rewardEntries
                summaries = state.summaries
                hasLoadedSource = true
                rebuildUiState()
            }
        }
        viewModelScope.launch {
            accountRepository.observeHandPayments().collect { rows ->
                handPayments = rows
                if (hasLoadedSource) {
                    rebuildUiState()
                }
            }
        }
        viewModelScope.launch {
            categoryStore.observeCategories().collect { categories ->
                mutableUiState.update { current -> current.copy(categories = categories) }
            }
        }
    }

    fun selectBillOption(key: String): Unit {
        selectedBillKey = key
        activityLimit = ACTIVITY_PAGE
        rebuildUiState()
    }

    fun onEvent(event: AccountsEvent): Unit {
        when (event) {
            is AccountsEvent.MergeCard -> viewModelScope.launch {
                mutableEffects.emit(
                    when (val result = accountRepository.mergeCard(event.source, event.target)) {
                        CardMergeResult.Merged -> AccountsEffect.ShowMessage(R.string.card_merge_done)
                        CardMergeResult.Ineligible -> AccountsEffect.ShowMessage(R.string.card_merge_unavailable)
                        is CardMergeResult.Overlap -> AccountsEffect.MergeConflict(result.periodEndEpochMs)
                    }
                )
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
            is AccountsEvent.SetPointValue -> viewModelScope.launch {
                val ok: Boolean = runCatching {
                    accountRepository.setPointValue(accountId, event.pointValueMilliRupees)
                }.getOrDefault(false)
                if (!ok) {
                    mutableEffects.emit(AccountsEffect.ShowMessage(R.string.rewards_entry_save_failed))
                }
            }
            is AccountsEvent.SetOwnAccount -> viewModelScope.launch {
                if (!accountRepository.setOwnAccount(accountId, event.isOwn)) {
                    mutableEffects.emit(AccountsEffect.ShowMessage(R.string.notification_action_failed))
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
                rebuildUiState()
            }
            else -> Unit
        }
    }

    private fun rebuildUiState(): Unit {
        val nowEpochMs: Long = System.currentTimeMillis()
        val account = accounts.firstOrNull { row -> row.id == accountId }
        val metrics = account?.let { row -> AccountMetrics.forAccount(row, statements, transactions) }
        val accountStatements = statements
            .filter { row -> row.accountId == accountId && row.deletedAtEpochMs == null }
            .sortedByDescending { row -> row.dueDateEpochMs }
        val isCard: Boolean = account?.kind == "CREDIT_CARD" && account.isApproved
        val billOptions: List<CardDetailBillOption> = if (account != null && account.kind == "CREDIT_CARD") {
            CardDetailBillCycles.options(account, statements, nowEpochMs)
        } else {
            emptyList()
        }
        val defaultBillKey: String? = CardDetailBillCycles.defaultKey(billOptions, statements)
        val billKey: String? = selectedBillKey?.takeIf { key ->
            billOptions.any { option -> option.key == key }
        } ?: defaultBillKey
        selectedBillKey = billKey
        val cardPaymentRows: List<TransactionEntity> = if (account == null) {
            emptyList()
        } else {
            transactions.filter { row ->
                row.deletedAtEpochMs == null && row.isReviewed && row.possibleDuplicateOfId == null &&
                    (
                        row.type == "TRANSFER" &&
                            (row.transferCounterpartyAccountId ?: row.accountId) == account.id ||
                            row.type == "CREDIT" && row.accountId == account.id &&
                            TransactionTags.decode(row.tagsJson).any { tag ->
                                tag == "repayment" || tag == "bill_payment"
                            }
                    )
            }
        }
        val links = StatementPaymentAllocation.allocate(
            statements = accountStatements.map { statement ->
                StatementSlot(
                    id = statement.id,
                    effectiveDateEpochMs = statement.statementDateEpochMs ?: statement.createdAtEpochMs,
                    dueDateEpochMs = statement.dueDateEpochMs,
                    totalDueMinor = statement.totalDueMinor
                )
            },
            payments = cardPaymentRows.map { row ->
                CardPayment(row.id, row.occurredAtEpochMs, row.amountMinor)
            },
            hands = handPayments
        )
        val transactionsById: Map<String, TransactionEntity> = cardPaymentRows.associateBy { row -> row.id }
        val paymentHistoryByStatement: Map<String, List<TransactionEntity>> = links.groupBy { link ->
            link.statementId
        }.mapValues { (_, rows) ->
            rows.mapNotNull { link -> transactionsById[link.transactionId] }
                .sortedByDescending { row -> row.occurredAtEpochMs }
        }
        val selectedBill: CardDetailBillSelection? = billOptions
            .firstOrNull { option -> option.key == billKey }
            ?.let { option -> buildBillSelection(option, account, paymentHistoryByStatement) }
        val sinceLastBill: CardDetailBillSelection? = billOptions
            .firstOrNull { option -> option.isSinceLastBill }
            ?.let { option -> buildBillSelection(option, account, paymentHistoryByStatement) }
        val currentMonth: SpendPeriod = SpendPeriod.currentMonth(nowEpochMs)
        val bankBreakdown: SpendBreakdown? = if (account != null && account.kind != "CREDIT_CARD") {
            breakdownFor(account.id, currentMonth)
        } else {
            null
        }
        val accountIdsByKind: Map<String, String> = accounts
            .filter { row -> row.deletedAtEpochMs == null && !row.isArchived }
            .associate { row -> row.id to row.kind }
        val monthRows: List<TransactionEntity> = transactions.filter { row ->
            row.accountId == accountId && row.isReviewed && row.deletedAtEpochMs == null &&
                row.possibleDuplicateOfId == null && row.occurredAtEpochMs >= currentMonth.startEpochMs &&
                row.occurredAtEpochMs < currentMonth.endEpochMs
        }
        // A move into this account is stored on the source row, so list it here too.
        val bankRows: List<TransactionEntity> = (
            monthRows + transactions.filter { row ->
                row.type == "TRANSFER" && row.transferCounterpartyAccountId == accountId &&
                    row.accountId != accountId && row.isReviewed && row.deletedAtEpochMs == null &&
                    row.possibleDuplicateOfId == null && row.occurredAtEpochMs >= currentMonth.startEpochMs &&
                    row.occurredAtEpochMs < currentMonth.endEpochMs
            }
            ).sortedByDescending { row -> row.occurredAtEpochMs }
        val rewardsCycle: SpendPeriod.CardCycle? = if (account != null && isCard) {
            AccountStatementDay.resolve(account, statements)?.let { day -> SpendPeriod.currentCycle(day, nowEpochMs) }
        } else {
            null
        }
        val rewardPeriod: SpendPeriod = rewardsCycle ?: currentMonth
        val rewards: CardRewards? = if (account != null && isCard) {
            RewardsSummary.forCard(
                account, rewardEntries, transactions, rewardPeriod.startEpochMs, rewardPeriod.endEpochMs, nowEpochMs
            )
        } else {
            null
        }
        val latestStatement: StatementSummaryEntity? = if (account != null && isCard) {
            StatementSummaries.latestFor(account.id, summaries)
        } else {
            null
        }
        val displayedActivity: List<TransactionEntity> = if (account?.kind == "CREDIT_CARD") {
            selectedBill?.activity ?: emptyList()
        } else {
            bankRows
        }
        mutableUiState.value = CardDetailUiState(
            isReady = hasLoadedSource,
            account = account,
            metrics = metrics,
            activity = displayedActivity.take(activityLimit),
            hasMoreActivity = displayedActivity.size > activityLimit,
            categories = mutableUiState.value.categories,
            accounts = accounts,
            statements = accountStatements,
            billOptions = billOptions,
            selectedBill = selectedBill,
            sinceLastBill = sinceLastBill,
            bankSpendMinor = bankBreakdown?.netMinor ?: 0L,
            bankMoneyInMinor = monthRows.filter { row -> row.type == "CREDIT" }.sumOf { row -> row.amountMinor },
            bankCardBillsMinor = monthRows.filter { row ->
                row.type == "TRANSFER" && accountIdsByKind[row.transferCounterpartyAccountId] == "CREDIT_CARD"
            }.sumOf { row -> row.amountMinor },
            bankOtherTransfersMinor = monthRows.filter { row ->
                val targetKind: String? = accountIdsByKind[row.transferCounterpartyAccountId]
                row.type == "TRANSFER" && targetKind != null && targetKind != "CREDIT_CARD"
            }.sumOf { row -> row.amountMinor },
            bankCategoryTotals = bankBreakdown?.byCategory ?: emptyMap(),
            rewards = rewards,
            rewardsCycle = rewardsCycle,
            rewardEntries = rewardEntries.filter { row -> row.accountId == accountId && row.deletedAtEpochMs == null }
                .sortedByDescending { row -> row.occurredAtEpochMs }
                .take(REWARD_ENTRY_LIMIT),
            lastStatement = latestStatement,
            lastStatementCost = latestStatement?.let { row ->
                StatementSummaries.costOf(row, account?.pointValueMilliRupees)
            }
        )
    }

    private fun buildBillSelection(
        option: CardDetailBillOption,
        account: com.ftracker.mobile.feature.accounts.data.local.AccountEntity?,
        paymentHistoryByStatement: Map<String, List<TransactionEntity>>
    ): CardDetailBillSelection {
        val breakdown: SpendBreakdown = if (account == null) {
            SpendBreakdown(0L, 0L, 0L, 0L, emptyMap(), emptyMap())
        } else {
            breakdownFor(account.id, option.period)
        }
        val statement: com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity? = option.statement
        val amountMinor: Long = statement?.let { row ->
            (row.totalDueMinor - row.paidMinor).coerceAtLeast(0L)
        } ?: breakdown.netMinor
        return CardDetailBillSelection(
            option = option,
            breakdown = breakdown,
            activity = account?.let { row -> activityFor(row.id, option.period) } ?: emptyList(),
            paymentHistory = statement?.let { row -> paymentHistoryByStatement[row.id] }.orEmpty(),
            amountMinor = amountMinor
        )
    }

    private fun breakdownFor(accountId: String, period: SpendPeriod): SpendBreakdown =
        SpendBreakdown.compute(
            rows = transactions,
            accounts = accounts,
            scope = SpendScope.Account(accountId),
            startMs = period.startEpochMs,
            endMs = period.endEpochMs
        )

    private fun activityFor(accountId: String, period: SpendPeriod): List<TransactionEntity> =
        transactions.filter { row ->
            row.accountId == accountId && row.isReviewed && row.deletedAtEpochMs == null &&
                row.possibleDuplicateOfId == null && row.occurredAtEpochMs >= period.startEpochMs &&
                row.occurredAtEpochMs < period.endEpochMs && SpendFilter.kindOf(row) != SpendFilter.Kind.NONE
        }.sortedByDescending { row -> row.occurredAtEpochMs }

    companion object {
        const val ARG_ACCOUNT_ID: String = "accountId"
        private const val ACTIVITY_PAGE: Int = 50
        private const val REWARD_ENTRY_LIMIT: Int = 20
    }

    private data class Source(
        val accounts: List<com.ftracker.mobile.feature.accounts.data.local.AccountEntity>,
        val statements: List<com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity>,
        val transactions: List<TransactionEntity>,
        val rewardEntries: List<com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity>,
        val summaries: List<StatementSummaryEntity>
    )
}
