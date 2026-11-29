package com.ftracker.mobile.feature.accounts.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Rewards and charges printed on one imported card statement. One row per card and period end, so a
 * re-import updates it in place. A null figure means the statement does not print it, never zero.
 * [rewardEntryId] is the EARNED points entry this statement created, if any.
 */
@Entity(
    tableName = "statement_summaries",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["accountId", "periodEndEpochMs"], unique = true),
        Index(value = ["updatedAtEpochMs"])
    ]
)
data class StatementSummaryEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    val sourceBankCode: String,
    val periodStartEpochMs: Long,
    val periodEndEpochMs: Long,
    val cashbackMinor: Long?,
    val pointsEarned: Long?,
    val pointsLabel: String?,
    val interestMinor: Long?,
    val feesMinor: Long?,
    val gstMinor: Long?,
    val rewardEntryId: String?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)
