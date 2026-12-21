package com.ftracker.mobile.feature.transactions.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Local teach-the-parser rule. Stores sender + token template only; never raw alert, VPA, or amount. */
@Entity(
    tableName = "user_alert_templates",
    indices = [Index(value = ["sender"])]
)
data class UserAlertTemplateEntity(
    @PrimaryKey val id: String,
    val sender: String,
    val template: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?
)
