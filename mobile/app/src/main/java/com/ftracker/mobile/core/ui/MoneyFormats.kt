package com.ftracker.mobile.core.ui

import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TransactionType
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

object MoneyFormats {
    private const val MINOR_UNIT_DIVISOR: Double = 100.0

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
        return formatter.format(amountMinor.toDouble() / MINOR_UNIT_DIVISOR)
    }

    fun amountColorRes(type: TransactionType?): Int {
        return when (type) {
            TransactionType.CREDIT -> R.color.finance_income
            TransactionType.DEBIT -> R.color.finance_expense
            else -> R.color.brand_on_surface
        }
    }
}
