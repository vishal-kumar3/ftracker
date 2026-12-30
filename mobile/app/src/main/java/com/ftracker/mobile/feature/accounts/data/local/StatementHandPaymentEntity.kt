package com.ftracker.mobile.feature.accounts.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ftracker.mobile.feature.accounts.domain.HandPayment

/** An amount the user recorded by hand against a statement, kept apart from detected repayments. Phone-only. */
@Entity(
    tableName = "statement_hand_payments",
    foreignKeys = [
        ForeignKey(
            entity = CardStatementEntity::class,
            parentColumns = ["id"],
            childColumns = ["statementId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["statementId"])]
)
data class StatementHandPaymentEntity(
    @PrimaryKey val id: String,
    val statementId: String,
    val amountMinor: Long,
    val recordedAtEpochMs: Long,
    /** Comma-separated repayment ids already counted when this was recorded, so it can never be one of them. */
    val excludedTransactionIds: String,
    /** How much of this record a detected repayment currently covers. Written by `StatementPaymentLinker`. */
    val matchedMinor: Long
) {
    fun toDomain(): HandPayment = HandPayment(
        id = id,
        statementId = statementId,
        amountMinor = amountMinor,
        recordedAtEpochMs = recordedAtEpochMs,
        excludedTransactionIds = excludedTransactionIds.split(',').filter { value -> value.isNotEmpty() }.toSet(),
        matchedMinor = matchedMinor
    )
}
