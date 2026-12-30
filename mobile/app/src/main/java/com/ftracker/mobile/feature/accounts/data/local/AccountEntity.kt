package com.ftracker.mobile.feature.accounts.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "accounts",
    indices = [
        Index(value = ["bankCode", "lastDigits", "kind"], unique = true),
        Index(value = ["updatedAtEpochMs"])
    ]
)
data class AccountEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val kind: String,
    val bankCode: String?,
    val lastDigits: String?,
    val currencyCode: String,
    val creditLimitMinor: Long?,
    val rewardBaseBps: Int?,
    val rewardCategoryJson: String?,
    val colorHex: String?,
    val isArchived: Boolean,
    val isApproved: Boolean,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?,
    /** User-set closing day of the card's cycle (1–31). Credit cards only; null = learn from statements. */
    val statementDay: Int? = null,
    /** Value of one reward point in milli-rupees (₹0.25 = 250). Null = "value unknown". */
    val pointValueMilliRupees: Int? = null,
    /** A merged tombstone keeps its issuer identity for subsequent alerts. Phone-local. */
    val mergedIntoAccountId: String? = null,
    /**
     * Credit cards: flag utilization at or above this share of the limit (1–100). 0 = off. Defaults to 30 (a common
     * tip, not a rule) for every account; only shown for a credit card with a limit.
     */
    @ColumnInfo(defaultValue = "30")
    val utilizationTargetPercent: Int = UtilizationTarget.DEFAULT_PERCENT,
    /** Bank accounts: false stops moves to or from it being detected as own transfers. Phone-only. */
    @ColumnInfo(defaultValue = "1")
    val isOwnAccount: Boolean = true
)
