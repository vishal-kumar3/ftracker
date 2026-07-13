package com.ftracker.mobile.feature.accounts.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "card_statements",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["accountId", "dueDateEpochMs"]),
        Index(value = ["sourceAlertId"], unique = true),
        Index(value = ["updatedAtEpochMs"])
    ]
)
data class CardStatementEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    val sourceAlertId: String?,
    val totalDueMinor: Long,
    val minimumDueMinor: Long?,
    val dueDateEpochMs: Long,
    val statementDateEpochMs: Long?,
    val paidMinor: Long,
    val status: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?
)
