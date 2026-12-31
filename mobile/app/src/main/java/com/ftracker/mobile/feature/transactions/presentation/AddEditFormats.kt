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

    /** Typed amount with Indian grouping (1,00,000.5), keeping the decimals exactly as typed. */
    fun groupAmount(input: String): String {
        val plain: String = input.filter { char -> char.isDigit() || char == '.' }
        val dot: Int = plain.indexOf('.').let { index -> if (index < 0) plain.length else index }
        val whole: String = plain.substring(0, dot)
        val grouped: String = if (whole.length <= 3) {
            whole
        } else {
            whole.dropLast(3).reversed().chunked(2).joinToString(",").reversed() + "," + whole.takeLast(3)
        }
        return grouped + plain.substring(dot)
    }

    /** Where the cursor goes in [grouped] so that [charsBefore] non-comma characters stay behind it. */
    fun cursorAfter(grouped: String, charsBefore: Int): Int {
        var index: Int = 0
        var seen: Int = 0
        while (index < grouped.length && seen < charsBefore) {
            if (grouped[index] != ',') {
                seen++
            }
            index++
        }
        return index
    }

    /** The first [limit] ids, with the selected one swapped in last so it is never hidden behind "More". */
    fun visibleCategoryIds(ids: List<String>, selectedId: String?, limit: Int = 3): List<String> {
        val first: List<String> = ids.take(limit)
        if (selectedId == null || selectedId in first || selectedId !in ids) {
            return first
        }
        return first.dropLast(1) + selectedId
    }

    /** A move needs two accounts and they must differ; a null side is not picked yet. */
    fun isValidTransferPair(fromAccountId: String?, toAccountId: String?): Boolean {
        return fromAccountId != null && toAccountId != null && fromAccountId != toAccountId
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
