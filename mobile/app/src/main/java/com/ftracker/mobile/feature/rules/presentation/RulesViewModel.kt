package com.ftracker.mobile.feature.rules.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import com.ftracker.mobile.feature.rules.domain.MerchantRuleMatcher
import com.ftracker.mobile.feature.rules.domain.MerchantRuleRow
import com.ftracker.mobile.feature.rules.domain.MerchantRuleStore
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.CategoryStore
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.insights.domain.SpendFilter
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

class RulesViewModel(
    application: Application
) : AndroidViewModel(application) {
    private val app: FtrackerApplication = application as FtrackerApplication
    private val ruleStore: MerchantRuleStore = app.merchantRuleStore
    private val categoryStore: CategoryStore = app.categoryStore
    private val accountRepository: AccountRepository = app.accountRepository
    private val inboxRepository: com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository =
        app.transactionInboxRepository
    private val monthPeriod: SpendPeriod = SpendPeriod.currentMonth(System.currentTimeMillis())
    private val monthLabel: String = Instant.ofEpochMilli(monthPeriod.startEpochMs)
        .atZone(SpendPeriod.IST)
        .format(DateTimeFormatter.ofPattern("MMMM", Locale.getDefault()))
    private var storedRules: List<MerchantRuleRow> = emptyList()
    private var inboxItems: List<TransactionInboxItem> = emptyList()
    private var transactions: List<TransactionEntity> = emptyList()
    private var categories: List<LedgerCategory> = emptyList()
    private val mutableUiState: MutableStateFlow<RulesUiState> = MutableStateFlow(RulesUiState())
    val uiState: StateFlow<RulesUiState> = mutableUiState.asStateFlow()
    private val mutableEffects: MutableSharedFlow<RulesEffect> = MutableSharedFlow()
    val effects: SharedFlow<RulesEffect> = mutableEffects.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(
                categoryStore.observeCategories(),
                ruleStore.observeRules(),
                inboxRepository.observePendingInbox(),
                accountRepository.observeActiveTransactions()
            ) { categories, rules, inboxItems, transactions ->
                RulesSource(categories, rules, inboxItems, transactions)
            }.collect { source ->
                categories = source.categories
                storedRules = source.rules
                inboxItems = source.inboxItems
                transactions = source.transactions
                mutableUiState.update { current ->
                    val categoryId: String =
                        if (categories.any { row -> row.id == current.editorCategoryId }) {
                            current.editorCategoryId
                        } else {
                            categories.firstOrNull()?.id ?: "dining"
                        }
                    current.copy(
                        rules = ruleLines(),
                        categories = categories,
                        monthLabel = monthLabel,
                        isLoaded = true,
                        editorCategoryId = categoryId,
                        editorInboxMatches = editorInboxMatches(
                            current.editorRuleId,
                            current.editorMerchant,
                            categoryId
                        )
                    )
                }
            }
        }
    }

    fun onEvent(event: RulesEvent): Unit {
        when (event) {
            is RulesEvent.BeginEdit -> beginEdit(event.ruleId)
            is RulesEvent.SetEditorMerchant -> mutableUiState.update { current ->
                current.copy(
                    editorMerchant = event.value,
                    editorInboxMatches = editorInboxMatches(
                        current.editorRuleId,
                        event.value,
                        current.editorCategoryId
                    )
                )
            }
            is RulesEvent.SetEditorCategory -> mutableUiState.update { current ->
                current.copy(
                    editorCategoryId = event.categoryId,
                    editorInboxMatches = editorInboxMatches(
                        current.editorRuleId,
                        current.editorMerchant,
                        event.categoryId
                    )
                )
            }
            RulesEvent.CloseEditor -> mutableUiState.update { current ->
                current.copy(isEditorOpen = false)
            }
            RulesEvent.SaveEditor -> viewModelScope.launch { saveEditor() }
            is RulesEvent.DeleteRule -> viewModelScope.launch { deleteRule(event.id) }
            is RulesEvent.UndoDelete -> viewModelScope.launch {
                if (storedRules.none { row -> row.id == event.previous.id }) {
                    val updated: MutableList<MerchantRuleRow> = storedRules.toMutableList()
                    updated.add(event.position.coerceIn(0, updated.size), event.previous)
                    persistRules(updated)
                }
            }
        }
    }

    private fun beginEdit(ruleId: String?): Unit {
        val rule: MerchantRuleRow? = ruleId?.let { id ->
            storedRules.firstOrNull { row -> row.id == id && row.counterpartyId == null }
        }
        if (ruleId != null && rule == null) {
            return
        }
        val categoryId: String = rule?.categoryId ?: categories.firstOrNull()?.id ?: "dining"
        mutableUiState.update { current ->
            current.copy(
                isEditorOpen = true,
                editorRuleId = rule?.id,
                editorMerchant = rule?.merchantContains.orEmpty(),
                editorCategoryId = categoryId,
                editorInboxMatches = editorInboxMatches(rule?.id, rule?.merchantContains.orEmpty(), categoryId)
            )
        }
    }

    private suspend fun saveEditor(): Unit {
        val state: RulesUiState = mutableUiState.value
        val merchant: String = state.editorMerchant.trim()
        if (merchant.isEmpty()) {
            mutableEffects.emit(RulesEffect.InvalidMerchant)
            return
        }
        if (categories.none { row -> row.id == state.editorCategoryId }) {
            mutableEffects.emit(RulesEffect.InvalidMerchant)
            return
        }
        val oldRule: MerchantRuleRow? = state.editorRuleId?.let { id ->
            storedRules.firstOrNull { row -> row.id == id && row.counterpartyId == null }
        }
        if (state.editorRuleId != null && oldRule == null) {
            return
        }
        val rule: MerchantRuleRow = MerchantRuleRow(
            id = oldRule?.id ?: UUID.randomUUID().toString(),
            merchantContains = merchant,
            categoryId = state.editorCategoryId,
            updatedAtEpochMs = System.currentTimeMillis()
        )
        val updated: MutableList<MerchantRuleRow> = storedRules.toMutableList()
        val position: Int = oldRule?.let { current -> updated.indexOfFirst { row -> row.id == current.id } }
            ?: -1
        if (position >= 0) {
            updated[position] = rule
        } else {
            updated.add(rule)
        }
        persistRules(updated)
        mutableUiState.update { current -> current.copy(isEditorOpen = false) }
        mutableEffects.emit(RulesEffect.Saved)
    }

    private suspend fun deleteRule(ruleId: String): Unit {
        val position: Int = storedRules.indexOfFirst { row ->
            row.id == ruleId && row.counterpartyId == null
        }
        if (position < 0) {
            return
        }
        val previous: MerchantRuleRow = storedRules[position]
        val updated: List<MerchantRuleRow> = storedRules.filterNot { row -> row.id == ruleId }
        persistRules(updated)
        mutableUiState.update { current ->
            current.copy(isEditorOpen = false)
        }
        mutableEffects.emit(RulesEffect.Deleted(previous, position))
    }

    private suspend fun persistRules(updated: List<MerchantRuleRow>): Unit {
        storedRules = updated
        ruleStore.replaceRules(updated)
        mutableUiState.update { current -> current.copy(rules = ruleLines()) }
    }

    private fun ruleLines(): List<RuleLine> {
        val merchantRules: List<MerchantRuleRow> = storedRules.filter { row -> row.counterpartyId == null }
        val labels: Map<String, String> = categories.associate { row -> row.id to row.displayLabel }
        // One match per month row, not one ledger pass per rule.
        val startMs: Long = monthPeriod.startEpochMs
        val endMs: Long = monthPeriod.endEpochMs
        val spendCounts: Map<String?, Int> = transactions.asSequence()
            .filter { row ->
                row.occurredAtEpochMs >= startMs && row.occurredAtEpochMs < endMs &&
                    SpendFilter.kindOf(row) == SpendFilter.Kind.GROSS
            }
            .groupingBy { row ->
                MerchantRuleMatcher.matchRule(row.merchantName, storedRules, row.counterpartyId)?.id
            }
            .eachCount()
        return merchantRules.map { rule ->
            RuleLine(
                id = rule.id,
                merchantContains = rule.merchantContains,
                categoryId = rule.categoryId,
                categoryLabel = labels[rule.categoryId] ?: rule.categoryId,
                monthSpendCount = spendCounts[rule.id] ?: 0
            )
        }
    }

    private fun editorInboxMatches(ruleId: String?, merchant: String, categoryId: String): Int {
        val rule: MerchantRuleRow = MerchantRuleRow(
            id = ruleId ?: DRAFT_RULE_ID,
            merchantContains = merchant,
            categoryId = categoryId,
            updatedAtEpochMs = 0L
        )
        val candidateRules: MutableList<MerchantRuleRow> = storedRules.toMutableList()
        val position: Int = candidateRules.indexOfFirst { row -> row.id == ruleId }
        if (position >= 0) {
            candidateRules[position] = rule
        } else {
            candidateRules.add(rule)
        }
        return RuleMatchCounts.waitingInbox(rule, candidateRules, inboxItems)
    }

    private data class RulesSource(
        val categories: List<LedgerCategory>,
        val rules: List<MerchantRuleRow>,
        val inboxItems: List<TransactionInboxItem>,
        val transactions: List<TransactionEntity>
    )

    private companion object {
        const val DRAFT_RULE_ID: String = "new-rule-draft"
    }
}
