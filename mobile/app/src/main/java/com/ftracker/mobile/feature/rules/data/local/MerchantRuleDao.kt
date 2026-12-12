package com.ftracker.mobile.feature.rules.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MerchantRuleDao {
    @Query("SELECT * FROM merchant_rules ORDER BY position ASC")
    suspend fun listAll(): List<MerchantRuleEntity>

    @Query("SELECT * FROM merchant_rules ORDER BY position ASC")
    fun observeAll(): Flow<List<MerchantRuleEntity>>

    @Query("DELETE FROM merchant_rules")
    suspend fun deleteAll(): Unit

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<MerchantRuleEntity>): Unit
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(row: MerchantRuleEntity): Long
    @Query("SELECT * FROM merchant_rules WHERE counterpartyId = :counterpartyId LIMIT 1")
    suspend fun findForCounterparty(counterpartyId: String): MerchantRuleEntity?
}
