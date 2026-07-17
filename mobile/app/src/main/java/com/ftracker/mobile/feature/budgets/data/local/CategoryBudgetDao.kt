package com.ftracker.mobile.feature.budgets.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryBudgetDao {
    @Query("SELECT * FROM category_budgets ORDER BY categoryId ASC")
    suspend fun listAll(): List<CategoryBudgetEntity>

    @Query("SELECT * FROM category_budgets ORDER BY categoryId ASC")
    fun observeAll(): Flow<List<CategoryBudgetEntity>>

    @Query("DELETE FROM category_budgets")
    suspend fun deleteAll(): Unit

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<CategoryBudgetEntity>): Unit
}
