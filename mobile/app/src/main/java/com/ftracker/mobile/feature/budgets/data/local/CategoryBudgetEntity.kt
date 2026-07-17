package com.ftracker.mobile.feature.budgets.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "category_budgets")
data class CategoryBudgetEntity(
    @PrimaryKey
    val categoryId: String,
    val amountMinor: Long,
    val updatedAtEpochMs: Long
)
