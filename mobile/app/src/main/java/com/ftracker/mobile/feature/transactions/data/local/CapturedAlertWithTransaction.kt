package com.ftracker.mobile.feature.transactions.data.local

import androidx.room.Embedded
import androidx.room.Relation

data class CapturedAlertWithTransaction(
    @Embedded val alert: CapturedAlertEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "sourceAlertId"
    )
    val transaction: TransactionEntity?,
    @Relation(
        parentColumn = "id",
        entityColumn = "sourceAlertId"
    )
    val facts: TransactionFactEntity?
)
