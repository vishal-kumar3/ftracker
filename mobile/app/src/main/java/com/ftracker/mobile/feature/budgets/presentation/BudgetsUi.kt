package com.ftracker.mobile.feature.budgets.presentation

data class BudgetLine(
    val categoryId: String,
    val label: String,
    val amountMajor: String,
    val usualAmountMinor: Long?,
    val emoji: String?
)

data class BudgetsUiState(
    val lines: List<BudgetLine> = emptyList(),
    val totalBudgetMinor: Long = 0L
)

sealed interface BudgetsEvent {
    data class Save(val amountsByCategoryId: Map<String, String>) : BudgetsEvent
}

sealed interface BudgetsEffect {
    data object Saved : BudgetsEffect
    data object InvalidAmount : BudgetsEffect
}
