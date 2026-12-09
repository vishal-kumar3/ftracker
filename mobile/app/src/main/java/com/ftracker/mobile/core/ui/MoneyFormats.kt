package com.ftracker.mobile.core.ui

import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TransactionType
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

object MoneyFormats {
    /** Paise per rupee, as a scale: exact decimal (`BigDecimal.valueOf(minor, 2)`), no `Double` rounding. */
    private const val MINOR_UNIT_SCALE: Int = 2

    fun formatSignedAmount(
        amountMinor: Long,
        currencyCode: String,
        type: TransactionType?,
        locale: Locale = Locale.getDefault()
    ): String {
        val absolute: String = formatAbsolute(amountMinor, currencyCode, locale)
        return when (type) {
            TransactionType.CREDIT -> "+$absolute"
            TransactionType.DEBIT -> "−$absolute"
            TransactionType.TRANSFER -> absolute
            null -> absolute
        }
    }

    fun formatAbsolute(
        amountMinor: Long,
        currencyCode: String,
        locale: Locale = Locale.getDefault()
    ): String {
        val formatter: NumberFormat = NumberFormat.getCurrencyInstance(locale)
        formatter.currency = Currency.getInstance(currencyCode)
        return formatter.format(BigDecimal.valueOf(amountMinor, MINOR_UNIT_SCALE))
    }

    fun amountColorRes(type: TransactionType?): Int {
        return when (type) {
            TransactionType.CREDIT -> R.color.c_money_credit
            TransactionType.DEBIT -> R.color.c_money_debit
            else -> R.color.c_text_primary
        }
    }
}
