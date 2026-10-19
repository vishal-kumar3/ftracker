package com.ftracker.mobile.core.ui.components

import java.text.DecimalFormatSymbols
import java.util.Locale

data class AmountParts(val whole: String, val cents: String)

object AmountText {
    fun split(formatted: String, locale: Locale): AmountParts {
        val separator: Char = DecimalFormatSymbols.getInstance(locale).monetaryDecimalSeparator
        val index: Int = formatted.lastIndexOf(separator)
        if (index < 0) {
            return AmountParts(formatted, "")
        }
        return AmountParts(formatted.substring(0, index), formatted.substring(index))
    }
}
