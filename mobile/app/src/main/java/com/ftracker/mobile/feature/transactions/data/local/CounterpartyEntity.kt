package com.ftracker.mobile.feature.transactions.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "counterparties",
    indices = [Index(value = ["displayName"]), Index(value = ["updatedAtEpochMs"])]
)
data class CounterpartyEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val displayName: String,
    val defaultCategoryId: String?,
    val ownAccountId: String?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?,
    /** False = never auto-file this merchant, even with the Settings switch on. Phone-only. */
    @androidx.room.ColumnInfo(defaultValue = "1")
    val isAutoApproveAllowed: Boolean = true
)

@Entity(
    tableName = "counterparty_identifiers",
    foreignKeys = [
        ForeignKey(
            entity = CounterpartyEntity::class,
            parentColumns = ["id"],
            childColumns = ["counterpartyId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["counterpartyId"]),
        Index(value = ["idType", "normalizedValue"], unique = true),
        Index(value = ["lastSeenAtEpochMs"])
    ]
)
data class CounterpartyIdentifierEntity(
    @PrimaryKey val id: String,
    val counterpartyId: String,
    val idType: String,
    val normalizedValue: String,
    val source: String,
    val confidence: Double,
    val lastSeenAtEpochMs: Long,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?
)
