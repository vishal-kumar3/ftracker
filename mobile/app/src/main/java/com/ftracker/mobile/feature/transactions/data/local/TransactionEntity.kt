package com.ftracker.mobile.feature.transactions.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.ColumnInfo
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity

@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = CapturedAlertEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceAlertId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["transferCounterpartyAccountId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["sourceAlertId"], unique = true),
        Index(value = ["reference"]),
        Index(value = ["occurredAtEpochMs"]),
        Index(value = ["updatedAtEpochMs"]),
        Index(value = ["deletedAtEpochMs"]),
        Index(value = ["accountId"]),
        Index(value = ["transferCounterpartyAccountId"])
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
    val categoryId: String?,
    val accountId: String?,
    val transferCounterpartyAccountId: String?,
    val note: String? = null,
    val tagsJson: String? = null,
    @ColumnInfo(defaultValue = "0") val isTimeUnknown: Boolean = false,
    val counterpartyId: String? = null
)
