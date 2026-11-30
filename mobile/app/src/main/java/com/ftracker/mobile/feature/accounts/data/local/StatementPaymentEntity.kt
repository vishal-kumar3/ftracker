package com.ftracker.mobile.feature.accounts.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity

/** How much of one repayment counts toward one card statement. Rebuilt per card by `StatementPaymentLinker`. */
@Entity(
    tableName = "statement_payments",
    primaryKeys = ["statementId", "transactionId"],
    foreignKeys = [
        ForeignKey(
            entity = CardStatementEntity::class,
            parentColumns = ["id"],
            childColumns = ["statementId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transactionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["transactionId"])]
)
data class StatementPaymentEntity(
    val statementId: String,
    val transactionId: String,
    val amountMinor: Long
)
