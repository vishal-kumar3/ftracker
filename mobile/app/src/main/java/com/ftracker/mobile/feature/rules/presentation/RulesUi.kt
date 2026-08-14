package com.ftracker.mobile.feature.rules.presentation

import com.ftracker.mobile.feature.transactions.domain.LedgerCategory

data class RuleLine(
    val id: String,
    val merchantContains: String,
    val categoryId: String,
    val categoryLabel: String
)

data class RulesUiState(
    val rules: List<RuleLine> = emptyList(),
    val categories: List<LedgerCategory> = emptyList(),
    val draftMerchant: String = "",
    val draftCategoryId: String = "dining"
)

sealed interface RulesEvent {
    data class SetDraftMerchant(val value: String) : RulesEvent
    data class SetDraftCategory(val categoryId: String) : RulesEvent
    data object Add : RulesEvent
    data class Remove(val id: String) : RulesEvent
    data object Save : RulesEvent
}

sealed interface RulesEffect {
    data object Saved : RulesEffect
    data object InvalidMerchant : RulesEffect
}
