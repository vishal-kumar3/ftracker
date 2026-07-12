package com.ftracker.mobile.feature.transactions.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = CapturedAlertEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceAlertId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["sourceAlertId"], unique = true),
        Index(value = ["reference"]),
        Index(value = ["occurredAtEpochMs"]),
        Index(value = ["updatedAtEpochMs"]),
        Index(value = ["deletedAtEpochMs"])
    ]
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    val sourceAlertId: String,
    val sourceBankCode: String?,
    val type: String,
    val amountMinor: Long,
    val currencyCode: String,
    val channel: String,
    val instrumentType: String,
    val instrumentLastDigits: String?,
    val merchantName: String?,
    val reference: String?,
    val availableBalanceMinor: Long?,
    val confidence: Double,
    val occurredAtEpochMs: Long,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?,
    val isReviewed: Boolean,
    val possibleDuplicateOfId: String?,
    val categoryId: String?
)
