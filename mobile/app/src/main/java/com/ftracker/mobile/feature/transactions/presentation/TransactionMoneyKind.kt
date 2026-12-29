package com.ftracker.mobile.feature.transactions.presentation

import com.ftracker.mobile.core.transactions.MoneyInSignals
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.insights.domain.MoneyKindTags
import com.ftracker.mobile.feature.transactions.domain.TransactionTags

enum class AddTransactionSegment {
    SPENT,
    RECEIVED,
    MOVED
}

enum class ReceivedTransactionKind {
    FRIEND_PAID_BACK,
    REFUND,
    INCOME
}

data class TransactionMoneyKind(
    val type: TransactionType,
    val tags: List<String>
)

enum class EditTransactionKind {
    EVERYDAY,
    ONE_OFF,
    MOVED_OWN,
    INVESTMENT,
    CARD_BILL_PAYMENT,
    REFUND,
    CASHBACK,
    FRIEND_PAYING_BACK,
    CARD_PAYMENT_RECEIVED,
    MOVED_FROM_OWN,
    INCOME
}

object TransactionMoneyKindMapping {
    private val moneyKindTags: Set<String> = setOf(
        MoneyInSignals.TAG_REFUND,
        MoneyInSignals.TAG_CASHBACK,
        MoneyInSignals.TAG_REPAYMENT,
        MoneyInSignals.TAG_BILL_PAYMENT,
        MoneyKindTags.OWN_TRANSFER,
        MoneyKindTags.INVESTMENT,
        MoneyKindTags.SPLIT_PAYBACK,
        MoneyKindTags.ONE_OFF,
        MoneyKindTags.NOT_ONE_OFF
    )

    fun forAdd(
        segment: AddTransactionSegment,
        receivedKind: ReceivedTransactionKind
    ): TransactionMoneyKind {
        return when (segment) {
            AddTransactionSegment.SPENT -> TransactionMoneyKind(TransactionType.DEBIT, emptyList())
            AddTransactionSegment.RECEIVED -> when (receivedKind) {
                ReceivedTransactionKind.FRIEND_PAID_BACK ->
                    TransactionMoneyKind(TransactionType.CREDIT, listOf(MoneyKindTags.SPLIT_PAYBACK))
                ReceivedTransactionKind.REFUND ->
                    TransactionMoneyKind(TransactionType.CREDIT, listOf(MoneyInSignals.TAG_REFUND))
                ReceivedTransactionKind.INCOME -> TransactionMoneyKind(TransactionType.CREDIT, emptyList())
            }
            AddTransactionSegment.MOVED ->
                TransactionMoneyKind(TransactionType.TRANSFER, listOf(MoneyKindTags.OWN_TRANSFER))
        }
    }

    fun forEdit(
        kind: EditTransactionKind,
        existingTags: List<String>,
        wasOneOff: Boolean
    ): TransactionMoneyKind {
        val type: TransactionType = when (kind) {
            EditTransactionKind.REFUND,
            EditTransactionKind.CASHBACK,
            EditTransactionKind.FRIEND_PAYING_BACK,
            EditTransactionKind.CARD_PAYMENT_RECEIVED,
            EditTransactionKind.INCOME -> TransactionType.CREDIT
            EditTransactionKind.MOVED_OWN,
            EditTransactionKind.MOVED_FROM_OWN -> TransactionType.TRANSFER
            else -> TransactionType.DEBIT
        }
        val selectedTags: Set<String> = when (kind) {
            EditTransactionKind.ONE_OFF -> setOf(MoneyKindTags.ONE_OFF)
            EditTransactionKind.MOVED_OWN,
            EditTransactionKind.MOVED_FROM_OWN -> setOf(MoneyKindTags.OWN_TRANSFER)
            EditTransactionKind.INVESTMENT -> setOf(MoneyKindTags.INVESTMENT)
            EditTransactionKind.CARD_BILL_PAYMENT -> setOf(MoneyInSignals.TAG_BILL_PAYMENT)
            EditTransactionKind.CARD_PAYMENT_RECEIVED -> setOf(MoneyInSignals.TAG_REPAYMENT)
            EditTransactionKind.REFUND -> setOf(MoneyInSignals.TAG_REFUND)
            EditTransactionKind.CASHBACK -> setOf(MoneyInSignals.TAG_CASHBACK)
            EditTransactionKind.FRIEND_PAYING_BACK -> setOf(MoneyKindTags.SPLIT_PAYBACK)
            EditTransactionKind.EVERYDAY,
            EditTransactionKind.INCOME -> emptySet()
        }
        val wasSelectedOneOff: Boolean = MoneyKindTags.ONE_OFF in existingTags || wasOneOff
        val keptTags: List<String> = existingTags.filterNot { tag ->
            tag in moneyKindTags && tag != MoneyKindTags.NOT_ONE_OFF
        }.filterNot { tag -> kind == EditTransactionKind.ONE_OFF && tag == MoneyKindTags.NOT_ONE_OFF }
        val result: List<String> = TransactionTags.normalize(selectedTags.toList() + keptTags)
        val correctedTags: List<String> = if (
            kind == EditTransactionKind.EVERYDAY && wasSelectedOneOff
        ) {
            MoneyKindTags.applyCorrection(
                tags = result,
                selected = emptySet(),
                wasOneOff = true,
                oneOffChanged = true
            )
        } else {
            result
        }
        return TransactionMoneyKind(type, correctedTags)
    }
}
