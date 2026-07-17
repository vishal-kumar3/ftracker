package com.ftracker.mobile.feature.budgets.domain

data class CategoryBudgetRow(
    val categoryId: String,
    val amountMinor: Long,
    val updatedAtEpochMs: Long
)

interface CategoryBudgetStore {
    suspend fun listBudgets(): List<CategoryBudgetRow>
    suspend fun replaceBudgets(budgets: List<CategoryBudgetRow>): Unit
}

class InMemoryCategoryBudgetStore : CategoryBudgetStore {
    private val rows: MutableMap<String, CategoryBudgetRow> = linkedMapOf()

    override suspend fun listBudgets(): List<CategoryBudgetRow> {
        return rows.values.sortedBy { row -> row.categoryId }
    }

    override suspend fun replaceBudgets(budgets: List<CategoryBudgetRow>): Unit {
        rows.clear()
        for (budget in budgets) {
            rows[budget.categoryId] = budget
        }
    }
}
