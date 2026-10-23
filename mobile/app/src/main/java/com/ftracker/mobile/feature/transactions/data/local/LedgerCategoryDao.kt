package com.ftracker.mobile.feature.transactions.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.ftracker.mobile.feature.transactions.domain.CategoryUsage
import kotlinx.coroutines.flow.Flow

@Dao
interface LedgerCategoryDao {
    @Query("SELECT * FROM ledger_categories ORDER BY position ASC, id ASC")
    fun observeAll(): Flow<List<LedgerCategoryEntity>>

    @Query("SELECT * FROM ledger_categories ORDER BY position ASC, id ASC")
    suspend fun listAll(): List<LedgerCategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: LedgerCategoryEntity): Unit

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<LedgerCategoryEntity>): Unit

    @Query("DELETE FROM ledger_categories WHERE id = :id")
    suspend fun deleteById(id: String): Int

    @Query("DELETE FROM ledger_categories")
    suspend fun deleteAll(): Unit

    @Query(
        """
        SELECT categoryId, COUNT(*) AS uses, MAX(occurredAtEpochMs) AS lastUsedAtEpochMs
        FROM transactions
        WHERE isReviewed = 1 AND type = 'DEBIT' AND deletedAtEpochMs IS NULL AND categoryId IS NOT NULL
          AND occurredAtEpochMs >= :sinceEpochMs
        GROUP BY categoryId
        """
    )
    suspend fun categoryUsageSince(sinceEpochMs: Long): List<CategoryUsage>
}
