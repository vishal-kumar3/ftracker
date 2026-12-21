package com.ftracker.mobile.feature.transactions.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface UserAlertTemplateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(template: UserAlertTemplateEntity): Long

    @Query("SELECT * FROM user_alert_templates WHERE deletedAtEpochMs IS NULL ORDER BY updatedAtEpochMs DESC")
    suspend fun listActive(): List<UserAlertTemplateEntity>

    @Query(
        """
        UPDATE user_alert_templates
        SET deletedAtEpochMs = :now, updatedAtEpochMs = :now
        WHERE id = :id AND deletedAtEpochMs IS NULL
        """
    )
    suspend fun softDelete(id: String, now: Long): Int
}
