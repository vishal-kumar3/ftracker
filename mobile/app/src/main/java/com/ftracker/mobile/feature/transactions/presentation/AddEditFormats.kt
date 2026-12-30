package com.ftracker.mobile.feature.transactions.presentation

import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/** What a saved row does to its month's total. */
internal enum class MonthEffect { COUNTED, LOWERS, NOT_COUNTED }

internal object AddEditFormats {
    /** Rupees without ".00" for whole amounts. */
    fun rupees(amountMinor: Long, locale: Locale = Locale.getDefault()): String {
        val formatter: NumberFormat = NumberFormat.getCurrencyInstance(locale)
        formatter.currency = Currency.getInstance("INR")
        if (amountMinor % 100L == 0L) {
            formatter.minimumFractionDigits = 0
            formatter.maximumFractionDigits = 0
        }
        return formatter.format(BigDecimal.valueOf(amountMinor, 2))
    }

    /** The first [limit] ids, with the selected one swapped in last so it is never hidden behind "More". */
    fun visibleCategoryIds(ids: List<String>, selectedId: String?, limit: Int = 3): List<String> {
        val first: List<String> = ids.take(limit)
        if (selectedId == null || selectedId in first || selectedId !in ids) {
            return first
        }
        return first.dropLast(1) + selectedId
    }

    fun monthEffect(kind: EditTransactionKind): MonthEffect {
        return when (kind) {
            EditTransactionKind.EVERYDAY,
            EditTransactionKind.ONE_OFF,
            EditTransactionKind.INVESTMENT -> MonthEffect.COUNTED
            EditTransactionKind.REFUND,
            EditTransactionKind.CASHBACK,
            EditTransactionKind.FRIEND_PAYING_BACK -> MonthEffect.LOWERS
            EditTransactionKind.MOVED_OWN,
            EditTransactionKind.CARD_BILL_PAYMENT,
            EditTransactionKind.CARD_PAYMENT_RECEIVED,
            EditTransactionKind.MOVED_FROM_OWN,
            EditTransactionKind.INCOME -> MonthEffect.NOT_COUNTED
        }
    }
}
