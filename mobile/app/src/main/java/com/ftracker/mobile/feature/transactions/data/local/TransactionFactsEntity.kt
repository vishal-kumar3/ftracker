package com.ftracker.mobile.feature.transactions.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Entity(
    tableName = "transaction_facts",
    foreignKeys = [
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transactionId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class TransactionFactsEntity(
    @PrimaryKey val transactionId: String,
    val merchantRaw: String? = null,
    val payerName: String? = null,
    val payeeVpa: String? = null,
    val payeeAccountMask: String? = null,
    val payeeIfsc: String? = null,
    val payerVpa: String? = null,
    val payerAccountMask: String? = null,
    val payerIfsc: String? = null,
    val referenceKind: String? = null,
    val utr: String? = null,
    val rrn: String? = null,
    val orderId: String? = null,
    val gatewayDescriptor: String? = null,
    val fieldSourceJson: String? = null
)
