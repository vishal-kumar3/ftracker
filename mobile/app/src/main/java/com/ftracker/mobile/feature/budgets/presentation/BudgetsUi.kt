package com.ftracker.mobile.feature.budgets.presentation

data class BudgetLine(
    val categoryId: String,
    val label: String,
    val amountMajor: String
)

data class BudgetsUiState(
    val lines: List<BudgetLine> = emptyList()
)

sealed interface BudgetsEvent {
    data class Save(val amountsByCategoryId: Map<String, String>) : BudgetsEvent
}

sealed interface BudgetsEffect {
    data object Saved : BudgetsEffect
    data object InvalidAmount : BudgetsEffect
}
