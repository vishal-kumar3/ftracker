package com.ftracker.mobile.feature.spends.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.DeleteSyncUpdate
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.SyncMutationResult
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.YearMonth

data class SpendsUiState(
    val transactions: List<TransactionEntity> = emptyList(),
    val accounts: List<AccountEntity> = emptyList(),
    val categories: List<LedgerCategory> = emptyList(),
    val inboxItems: List<TransactionInboxItem> = emptyList(),
    val pendingInboxMatches: List<TransactionInboxItem> = emptyList(),
    val query: String = "",
    val filters: SpendsFilters = SpendsFilters(
        range = SpendsRange.Month(YearMonth.from(SpendPeriod.istDate(System.currentTimeMillis())))
    ),
    val result: SpendsListResult = SpendsListResult(emptyList(), emptyList(), 0, 0L),
    val nowEpochMs: Long = System.currentTimeMillis(),
    val isLoaded: Boolean = false
)

sealed interface SpendsEvent {
    data class QueryChanged(val query: String) : SpendsEvent
    data class FiltersChanged(val filters: SpendsFilters) : SpendsEvent
    data class DeleteTransaction(val transactionId: String) : SpendsEvent
    data class RestoreTransaction(val transactionId: String) : SpendsEvent
    data class SaveTransaction(val update: TransactionCandidateUpdate) : SpendsEvent
}

sealed interface SpendsEffect {
    data class ShowUndo(val messageResId: Int, val transactionId: String) : SpendsEffect
    data class ShowMessage(val messageResId: Int) : SpendsEffect
}

class SpendsViewModel(application: Application) : AndroidViewModel(application) {
    private val app: FtrackerApplication = application as FtrackerApplication
    private val repository: TransactionInboxRepository = app.transactionInboxRepository
    private val mutableUiState: MutableStateFlow<SpendsUiState> = MutableStateFlow(SpendsUiState())
    val uiState: StateFlow<SpendsUiState> = mutableUiState.asStateFlow()
    private val mutableEffects: MutableSharedFlow<SpendsEffect> = MutableSharedFlow()
    val effects: SharedFlow<SpendsEffect> = mutableEffects.asSharedFlow()

    private val queryInput: MutableStateFlow<String> = MutableStateFlow("")
    private val filtersInput: MutableStateFlow<SpendsFilters> = MutableStateFlow(mutableUiState.value.filters)

    init {
        val source: Flow<SpendsSource> = combine(
            combine(
                app.accountRepository.observeActiveTransactions(),
                app.accountRepository.observeAccounts(),
                app.categoryStore.observeCategories()
            ) { transactions, accounts, categories ->
                SpendsSource(transactions, accounts, categories)
            },
            repository.observePendingInbox()
        ) { loaded, inboxItems ->
            loaded.copy(inboxItems = inboxItems)
        }
        // The list is rebuilt off Main, and only once typing pauses.
        @OptIn(FlowPreview::class)
        val typedQuery: Flow<String> = queryInput.debounce { query -> if (query.isBlank()) 0L else SEARCH_DEBOUNCE_MS }
        viewModelScope.launch {
            combine(source, typedQuery, filtersInput) { loaded, query, filters ->
                build(loaded, query, filters, System.currentTimeMillis())
            }.flowOn(Dispatchers.Default).collect { built ->
                mutableUiState.update { state ->
                    state.copy(
                        transactions = built.source.transactions,
                        accounts = built.source.accounts,
                        categories = built.source.categories,
                        inboxItems = built.source.inboxItems,
                        result = built.result,
                        pendingInboxMatches = built.pendingInboxMatches,
                        nowEpochMs = built.nowEpochMs,
                        isLoaded = true
                    )
                }
            }
        }
    }

    fun onEvent(event: SpendsEvent): Unit {
        when (event) {
            is SpendsEvent.QueryChanged -> {
                mutableUiState.update { state -> state.copy(query = event.query) }
                queryInput.value = event.query
            }
            is SpendsEvent.FiltersChanged -> {
                mutableUiState.update { state -> state.copy(filters = event.filters) }
                filtersInput.value = event.filters
            }
            is SpendsEvent.DeleteTransaction -> viewModelScope.launch {
                val result: SyncMutationResult = repository.softDeleteIfNewer(
                    DeleteSyncUpdate(event.transactionId, System.currentTimeMillis())
                )
                if (result is SyncMutationResult.Applied) {
                    mutableEffects.emit(SpendsEffect.ShowUndo(R.string.transaction_deleted, event.transactionId))
                } else {
                    mutableEffects.emit(SpendsEffect.ShowMessage(R.string.notification_action_failed))
                }
            }
            is SpendsEvent.RestoreTransaction -> viewModelScope.launch {
                if (!repository.restoreDeleted(event.transactionId)) {
                    mutableEffects.emit(SpendsEffect.ShowMessage(R.string.notification_action_failed))
                }
            }
            is SpendsEvent.SaveTransaction -> viewModelScope.launch {
                val saved: Boolean = repository.editAndApprove(event.update)
                mutableEffects.emit(
                    SpendsEffect.ShowMessage(
                        if (saved) R.string.spends_saved else R.string.notification_action_failed
                    )
                )
            }
        }
    }

    private fun build(
        source: SpendsSource,
        query: String,
        filters: SpendsFilters,
        nowEpochMs: Long
    ): SpendsBuilt = SpendsBuilt(
        source = source,
        result = SpendsListBuilder.build(
            transactions = source.transactions,
            accounts = source.accounts,
            categories = source.categories,
            query = query,
            filters = filters,
            nowEpochMs = nowEpochMs
        ),
        pendingInboxMatches = matchingInboxItems(source.inboxItems, query, source.categories),
        nowEpochMs = nowEpochMs
    )

    private fun matchingInboxItems(
        items: List<TransactionInboxItem>,
        query: String,
        categories: List<LedgerCategory>
    ): List<TransactionInboxItem> {
        val needle: String = query.trim().lowercase()
        if (needle.isEmpty()) {
            return emptyList()
        }
        val amountQuery: String = needle.replace("₹", "").replace(",", "").trim()
        val amountMinor: Long? = amountQuery.toBigDecimalOrNull()
            ?.let { amount -> runCatching { amount.movePointRight(2).longValueExact() }.getOrNull() }
        val labels: Map<String, String> = categories.associate { category -> category.id to category.label }
        return items.filter { item ->
            if (!item.hasParsedTransaction || item.isReviewed) {
                false
            } else {
                val categoryLabel: String = item.categoryId?.let { id -> labels[id] }.orEmpty()
                val textMatches: Boolean = listOf(
                    item.merchantName,
                    item.title,
                    item.note,
                    item.categoryId,
                    categoryLabel
                ).any { value -> value?.lowercase()?.contains(needle) == true }
                val amountMatches: Boolean = amountMinor != null && item.amountMinor == amountMinor
                textMatches || amountMatches
            }
        }
    }

    private data class SpendsSource(
        val transactions: List<TransactionEntity>,
        val accounts: List<AccountEntity>,
        val categories: List<LedgerCategory>,
        val inboxItems: List<TransactionInboxItem> = emptyList()
    )

    private data class SpendsBuilt(
        val source: SpendsSource,
        val result: SpendsListResult,
        val pendingInboxMatches: List<TransactionInboxItem>,
        val nowEpochMs: Long
    )

    private companion object {
        const val SEARCH_DEBOUNCE_MS: Long = 150L
    }
}
