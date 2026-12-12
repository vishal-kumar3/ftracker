package com.ftracker.mobile.feature.rules.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "merchant_rules")
data class MerchantRuleEntity(
    @PrimaryKey
    val id: String,
    val merchantContains: String,
    val categoryId: String,
    val position: Int,
    val updatedAtEpochMs: Long,
    val counterpartyId: String? = null
)
