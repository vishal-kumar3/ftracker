package com.ftracker.mobile.feature.transactions.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface TransactionFactDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(fact: TransactionFactEntity): Long

    @Query("""
        SELECT t.id FROM transactions t
        LEFT JOIN transaction_facts f ON f.sourceAlertId = t.sourceAlertId
        WHERE f.sourceAlertId IS NULL
          AND t.sourceAlertId IS NOT NULL
          AND t.deletedAtEpochMs IS NULL
          AND t.id > :afterId
        ORDER BY t.id ASC
        LIMIT :limit
    """)
    suspend fun idsMissingFacts(afterId: String, limit: Int): List<String>
    @Query("SELECT * FROM transaction_facts WHERE sourceAlertId = :sourceAlertId LIMIT 1")
    suspend fun findByAlertId(sourceAlertId: String): TransactionFactEntity?
    @androidx.room.Query("DELETE FROM transaction_facts")
    suspend fun deleteAll(): Unit
}
