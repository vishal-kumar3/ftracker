package com.ftracker.mobile.feature.rules.presentation

import com.ftracker.mobile.feature.rules.domain.MerchantRuleRow
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory

data class RuleLine(
    val id: String,
    val merchantContains: String,
    val categoryId: String,
    val categoryLabel: String,
    val monthSpendCount: Int
)

data class RulesUiState(
    val rules: List<RuleLine> = emptyList(),
    val categories: List<LedgerCategory> = emptyList(),
    val monthLabel: String = "",
    val isLoaded: Boolean = false,
    val isEditorOpen: Boolean = false,
    val editorRuleId: String? = null,
    val editorMerchant: String = "",
    val editorCategoryId: String = "dining",
    val editorInboxMatches: Int = 0
)

sealed interface RulesEvent {
    data class BeginEdit(val ruleId: String?) : RulesEvent
    data class SetEditorMerchant(val value: String) : RulesEvent
    data class SetEditorCategory(val categoryId: String) : RulesEvent
    data object CloseEditor : RulesEvent
    data object SaveEditor : RulesEvent
    data class DeleteRule(val id: String) : RulesEvent
    data class UndoDelete(val previous: MerchantRuleRow, val position: Int) : RulesEvent
}

sealed interface RulesEffect {
    data object Saved : RulesEffect
    data object InvalidMerchant : RulesEffect
    data class Deleted(val previous: MerchantRuleRow, val position: Int) : RulesEffect
}
