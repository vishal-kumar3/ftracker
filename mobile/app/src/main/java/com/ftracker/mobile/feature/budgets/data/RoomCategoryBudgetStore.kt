package com.ftracker.mobile.feature.budgets.data

import com.ftracker.mobile.feature.budgets.data.local.CategoryBudgetDao
import com.ftracker.mobile.feature.budgets.data.local.CategoryBudgetEntity
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetRow
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomCategoryBudgetStore(
    private val dao: CategoryBudgetDao
) : CategoryBudgetStore {
    override suspend fun listBudgets(): List<CategoryBudgetRow> {
        return dao.listAll().map { entity -> mapRow(entity) }
    }

    override fun observeBudgets(): Flow<List<CategoryBudgetRow>> {
        return dao.observeAll().map { entities -> entities.map { entity -> mapRow(entity) } }
    }

    override suspend fun replaceBudgets(budgets: List<CategoryBudgetRow>): Unit {
        // ponytail: delete+insert without Room @Transaction; fine for small replace-all sets.
        dao.deleteAll()
        if (budgets.isEmpty()) {
            return
        }
        dao.insertAll(
            budgets.map { row ->
                CategoryBudgetEntity(
                    categoryId = row.categoryId,
                    amountMinor = row.amountMinor,
                    updatedAtEpochMs = row.updatedAtEpochMs
                )
            }
        )
    }

    private fun mapRow(entity: CategoryBudgetEntity): CategoryBudgetRow {
        return CategoryBudgetRow(
            categoryId = entity.categoryId,
            amountMinor = entity.amountMinor,
            updatedAtEpochMs = entity.updatedAtEpochMs
        )
    }
}
