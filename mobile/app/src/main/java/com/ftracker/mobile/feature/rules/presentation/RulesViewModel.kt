package com.ftracker.mobile.feature.rules.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.feature.rules.domain.MerchantRuleRow
import com.ftracker.mobile.feature.rules.domain.MerchantRuleStore
import com.ftracker.mobile.feature.transactions.domain.CategoryStore
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

class RulesViewModel(
    application: Application
) : AndroidViewModel(application) {
    private val app: FtrackerApplication = application as FtrackerApplication
    private val ruleStore: MerchantRuleStore = app.merchantRuleStore
    private val categoryStore: CategoryStore = app.categoryStore
    private val mutableUiState: MutableStateFlow<RulesUiState> = MutableStateFlow(RulesUiState())
    val uiState: StateFlow<RulesUiState> = mutableUiState.asStateFlow()
    private val mutableEffects: MutableSharedFlow<RulesEffect> = MutableSharedFlow()
    val effects: SharedFlow<RulesEffect> = mutableEffects.asSharedFlow()
    private var hydrated: Boolean = false

    init {
        viewModelScope.launch {
            combine(
                categoryStore.observeCategories(),
                ruleStore.observeRules()
            ) { categories, rules ->
                categories to rules
            }.collect { (categories, rules) ->
                val labels: Map<String, String> = categories.associate { row -> row.id to row.displayLabel }
                val lines: List<RuleLine> = rules.map { row ->
                    RuleLine(
                        id = row.id,
                        merchantContains = row.merchantContains,
                        categoryId = row.categoryId,
                        categoryLabel = labels[row.categoryId] ?: row.categoryId
                    )
                }
                mutableUiState.update { current ->
                    val draftCategoryId: String =
                        if (categories.any { row -> row.id == current.draftCategoryId }) {
                            current.draftCategoryId
                        } else {
                            categories.firstOrNull()?.id ?: "dining"
                        }
                    current.copy(
                        rules = if (hydrated) current.rules else lines,
                        categories = categories,
                        draftCategoryId = draftCategoryId
                    )
                }
                if (!hydrated) {
                    hydrated = true
                }
            }
        }
    }

    fun onEvent(event: RulesEvent): Unit {
        when (event) {
            is RulesEvent.SetDraftMerchant -> mutableUiState.update { current ->
                current.copy(draftMerchant = event.value)
            }
            is RulesEvent.SetDraftCategory -> mutableUiState.update { current ->
                current.copy(draftCategoryId = event.categoryId)
            }
            RulesEvent.Add -> addDraft()
            is RulesEvent.Remove -> mutableUiState.update { current ->
                current.copy(rules = current.rules.filter { line -> line.id != event.id })
            }
            RulesEvent.Save -> viewModelScope.launch { save() }
        }
    }

    private fun addDraft(): Unit {
        val state: RulesUiState = mutableUiState.value
        val merchant: String = state.draftMerchant.trim()
        if (merchant.isEmpty()) {
            viewModelScope.launch { mutableEffects.emit(RulesEffect.InvalidMerchant) }
            return
        }
        val category: LedgerCategory? = state.categories.firstOrNull { row ->
            row.id == state.draftCategoryId
        } ?: state.categories.firstOrNull()
        if (category == null) {
            return
        }
        val line: RuleLine = RuleLine(
            id = UUID.randomUUID().toString(),
            merchantContains = merchant,
            categoryId = category.id,
            categoryLabel = category.displayLabel
        )
        mutableUiState.update { current ->
            current.copy(rules = current.rules + line, draftMerchant = "")
        }
    }

    private suspend fun save(): Unit {
        val nowEpochMs: Long = System.currentTimeMillis()
        val rows: List<MerchantRuleRow> = mutableUiState.value.rules.map { line ->
            MerchantRuleRow(
                id = line.id,
                merchantContains = line.merchantContains.trim(),
                categoryId = line.categoryId,
                updatedAtEpochMs = nowEpochMs
            )
        }.filter { row -> row.merchantContains.isNotEmpty() }
        ruleStore.replaceRules(rows)
        mutableEffects.emit(RulesEffect.Saved)
    }
}
