package com.ftracker.mobile.feature.transactions.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "ledger_categories")
data class LedgerCategoryEntity(
    @PrimaryKey
    val id: String,
    val label: String,
    val position: Int,
    val isBuiltIn: Boolean,
    val updatedAtEpochMs: Long,
    val emoji: String? = null
)
