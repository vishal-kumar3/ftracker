package com.ftracker.mobile.feature.transactions.domain

import com.ftracker.mobile.core.transactions.TransactionType

internal object ManualTransactionTitle {
    fun forType(type: TransactionType): String =
        if (type == TransactionType.DEBIT) "Manual spend" else "Manual entry"
}
