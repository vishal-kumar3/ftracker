package com.ftracker.mobile.feature.accounts.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** One manual points-ledger line. kind: EARNED, REDEEMED, EXPIRED, or BALANCE (a statement snapshot). */
@Entity(
    tableName = "reward_entries",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["accountId", "occurredAtEpochMs"]),
        Index(value = ["updatedAtEpochMs"])
    ]
)
data class RewardEntryEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    val kind: String,
    val points: Long,
    val occurredAtEpochMs: Long,
    val note: String?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?
)
