package com.ftracker.mobile.feature.transactions.domain

import com.ftracker.mobile.core.transactions.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals

class ManualTransactionTitleTest {
    @Test
    fun onlyDebitManualEntriesUseSpendTitle(): Unit {
        assertEquals("Manual spend", ManualTransactionTitle.forType(TransactionType.DEBIT))
        assertEquals("Manual entry", ManualTransactionTitle.forType(TransactionType.CREDIT))
        assertEquals("Manual entry", ManualTransactionTitle.forType(TransactionType.TRANSFER))
    }
}
