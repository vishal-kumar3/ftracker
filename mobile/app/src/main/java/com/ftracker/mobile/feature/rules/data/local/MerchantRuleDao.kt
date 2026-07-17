package com.ftracker.mobile.feature.rules.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface MerchantRuleDao {
    @Query("SELECT * FROM merchant_rules ORDER BY position ASC")
    suspend fun listAll(): List<MerchantRuleEntity>

    @Query("DELETE FROM merchant_rules")
    suspend fun deleteAll(): Unit

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<MerchantRuleEntity>): Unit
}
