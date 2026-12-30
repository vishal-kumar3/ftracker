package com.ftracker.mobile.feature.home.presentation

import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

object HomeMoney {
    /** Whole rupees show no decimals, as in Figma; real paise are still shown, never rounded away. */
    fun format(amountMinor: Long, currencyCode: String = "INR", locale: Locale = Locale.getDefault()): String {
        val formatter: NumberFormat = NumberFormat.getCurrencyInstance(locale)
        formatter.currency = Currency.getInstance(currencyCode)
        val digits: Int = if (amountMinor % 100L == 0L) 0 else 2
        formatter.minimumFractionDigits = digits
        formatter.maximumFractionDigits = digits
        return formatter.format(BigDecimal.valueOf(amountMinor, 2))
    }
}
