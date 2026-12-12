package com.ftracker.mobile.feature.transactions.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "transaction_facts",
    foreignKeys = [
        ForeignKey(
            entity = CapturedAlertEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceAlertId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sourceAlertId"], unique = true)]
)
data class TransactionFactEntity(
    @PrimaryKey val id: String,
    val sourceAlertId: String,
    val merchantRaw: String?,
    val payerName: String?,
    val payeeVpa: String?,
    val payeeAccountMask: String?,
    val payeeIfsc: String?,
    val payerVpa: String?,
    val payerAccountMask: String?,
    val referenceKind: String?,
    val utr: String?,
    val rrn: String?,
    val orderId: String?,
    val gatewayDescriptor: String?,
    val fieldSourceJson: String?
)
