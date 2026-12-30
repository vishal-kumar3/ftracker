package com.ftracker.mobile.feature.transactions.presentation

import com.ftracker.mobile.core.transactions.MoneyInSignals
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.insights.domain.MoneyKindTags
import org.junit.Assert.assertEquals
import org.junit.Test

class TransactionMoneyKindMappingTest {
    @Test
    fun addSegmentAndReceivedKindMapToTypeAndTags(): Unit {
        assertEquals(
            TransactionMoneyKind(TransactionType.DEBIT, emptyList()),
            TransactionMoneyKindMapping.forAdd(AddTransactionSegment.SPENT, ReceivedTransactionKind.INCOME)
        )
        assertEquals(
            TransactionMoneyKind(TransactionType.CREDIT, listOf(MoneyKindTags.SPLIT_PAYBACK)),
            TransactionMoneyKindMapping.forAdd(AddTransactionSegment.RECEIVED, ReceivedTransactionKind.FRIEND_PAID_BACK)
        )
        assertEquals(
            TransactionMoneyKind(TransactionType.CREDIT, listOf(MoneyInSignals.TAG_REFUND)),
            TransactionMoneyKindMapping.forAdd(AddTransactionSegment.RECEIVED, ReceivedTransactionKind.REFUND)
        )
        assertEquals(
            TransactionMoneyKind(TransactionType.CREDIT, emptyList()),
            TransactionMoneyKindMapping.forAdd(AddTransactionSegment.RECEIVED, ReceivedTransactionKind.INCOME)
        )
        assertEquals(
            TransactionMoneyKind(TransactionType.TRANSFER, listOf(MoneyKindTags.OWN_TRANSFER)),
            TransactionMoneyKindMapping.forAdd(AddTransactionSegment.MOVED, ReceivedTransactionKind.INCOME)
        )
    }

    @Test
    fun editMoneyKindMapsToTypeAndTag(): Unit {
        val cases: List<Triple<EditTransactionKind, TransactionType, List<String>>> = listOf(
            Triple(EditTransactionKind.EVERYDAY, TransactionType.DEBIT, emptyList()),
            Triple(EditTransactionKind.ONE_OFF, TransactionType.DEBIT, listOf(MoneyKindTags.ONE_OFF)),
            Triple(EditTransactionKind.MOVED_OWN, TransactionType.TRANSFER, listOf(MoneyKindTags.OWN_TRANSFER)),
            Triple(EditTransactionKind.INVESTMENT, TransactionType.DEBIT, listOf(MoneyKindTags.INVESTMENT)),
            Triple(
                EditTransactionKind.CARD_BILL_PAYMENT,
                TransactionType.DEBIT,
                listOf(MoneyInSignals.TAG_BILL_PAYMENT)
            ),
            Triple(EditTransactionKind.REFUND, TransactionType.CREDIT, listOf(MoneyInSignals.TAG_REFUND)),
            Triple(EditTransactionKind.CASHBACK, TransactionType.CREDIT, listOf(MoneyInSignals.TAG_CASHBACK)),
            Triple(
                EditTransactionKind.FRIEND_PAYING_BACK,
                TransactionType.CREDIT,
                listOf(MoneyKindTags.SPLIT_PAYBACK)
            ),
            Triple(
                EditTransactionKind.CARD_PAYMENT_RECEIVED,
                TransactionType.CREDIT,
                listOf(MoneyInSignals.TAG_REPAYMENT)
            ),
            Triple(EditTransactionKind.MOVED_FROM_OWN, TransactionType.TRANSFER, listOf(MoneyKindTags.OWN_TRANSFER)),
            Triple(EditTransactionKind.INCOME, TransactionType.CREDIT, emptyList())
        )
        cases.forEach { (kind, expectedType, expectedTags) ->
            val actual: TransactionMoneyKind = TransactionMoneyKindMapping.forEdit(kind, emptyList(), false)
            assertEquals(expectedType, actual.type)
            assertEquals(expectedTags, actual.tags)
        }
    }

    @Test
    fun editKindReplacesOnlyMoneyKindTagsAndPreservesUserTags(): Unit {
        val actual: TransactionMoneyKind = TransactionMoneyKindMapping.forEdit(
            kind = EditTransactionKind.REFUND,
            existingTags = listOf("refund", "work", "lunch"),
            wasOneOff = false
        )
        assertEquals(TransactionType.CREDIT, actual.type)
        assertEquals(listOf("refund", "work", "lunch"), actual.tags)
    }

    @Test
    fun editingAutomaticOneOffToEverydayStoresCorrection(): Unit {
        val actual: TransactionMoneyKind = TransactionMoneyKindMapping.forEdit(
            kind = EditTransactionKind.EVERYDAY,
            existingTags = listOf("work"),
            wasOneOff = true
        )
        assertEquals(TransactionType.DEBIT, actual.type)
        assertEquals(listOf(MoneyKindTags.NOT_ONE_OFF, "work"), actual.tags)
    }

    @Test
    fun everydayKindKeepsExistingOneOffCorrection(): Unit {
        val actual: TransactionMoneyKind = TransactionMoneyKindMapping.forEdit(
            kind = EditTransactionKind.EVERYDAY,
            existingTags = listOf(MoneyKindTags.NOT_ONE_OFF, "work"),
            wasOneOff = false
        )
        assertEquals(listOf(MoneyKindTags.NOT_ONE_OFF, "work"), actual.tags)
    }
}
