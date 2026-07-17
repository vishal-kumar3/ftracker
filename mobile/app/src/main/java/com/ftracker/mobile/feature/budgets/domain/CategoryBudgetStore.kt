package com.ftracker.mobile.feature.budgets.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CategoryBudgetRow(
    val categoryId: String,
    val amountMinor: Long,
    val updatedAtEpochMs: Long
)

interface CategoryBudgetStore {
    suspend fun listBudgets(): List<CategoryBudgetRow>
    fun observeBudgets(): Flow<List<CategoryBudgetRow>>
    suspend fun replaceBudgets(budgets: List<CategoryBudgetRow>): Unit
}

class InMemoryCategoryBudgetStore : CategoryBudgetStore {
    private val rows: MutableMap<String, CategoryBudgetRow> = linkedMapOf()
    private val mutableRows: MutableStateFlow<List<CategoryBudgetRow>> =
        MutableStateFlow(emptyList())

    override suspend fun listBudgets(): List<CategoryBudgetRow> {
        return rows.values.sortedBy { row -> row.categoryId }
    }

    override fun observeBudgets(): Flow<List<CategoryBudgetRow>> {
        return mutableRows.asStateFlow()
    }

    override suspend fun replaceBudgets(budgets: List<CategoryBudgetRow>): Unit {
        rows.clear()
        for (budget in budgets) {
            rows[budget.categoryId] = budget
        }
        mutableRows.value = rows.values.sortedBy { row -> row.categoryId }
    }
}
