package com.ftracker.mobile.core.ui.components

import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.ui.MoneyFormats
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AmountTextTest {
    @Test
    fun split_enInAbsolute_keepsPaiseAfterSeparator(): Unit {
        val locale: Locale = Locale("en", "IN")
        val formatted: String = MoneyFormats.formatAbsolute(13633240L, "INR", locale)
        val actual: AmountParts = AmountText.split(formatted, locale)
        assertEquals(".40", actual.cents)
        assertTrue(actual.whole.contains("1,36,332") || actual.whole.contains("136,332"))
        assertEquals(formatted, actual.whole + actual.cents)
    }

    @Test
    fun split_zeroPaise_keepsCents(): Unit {
        val locale: Locale = Locale("en", "IN")
        val formatted: String = MoneyFormats.formatAbsolute(0L, "INR", locale)
        val actual: AmountParts = AmountText.split(formatted, locale)
        assertEquals(".00", actual.cents)
    }

    @Test
    fun split_signedDebit_keepsMinusInWhole(): Unit {
        val locale: Locale = Locale("en", "IN")
        val formatted: String = MoneyFormats.formatSignedAmount(
            amountMinor = 10000L,
            currencyCode = "INR",
            type = TransactionType.DEBIT,
            locale = locale
        )
        val actual: AmountParts = AmountText.split(formatted, locale)
        assertTrue(actual.whole.contains("−"))
        assertEquals(".00", actual.cents)
    }

    @Test
    fun split_usLocale_splitsAtDot(): Unit {
        val formatted: String = MoneyFormats.formatAbsolute(13633240L, "INR", Locale.US)
        val actual: AmountParts = AmountText.split(formatted, Locale.US)
        assertTrue(actual.cents.startsWith("."))
        assertTrue(actual.whole.contains("136"))
    }

    @Test
    fun split_withoutSeparator_returnsEmptyCents(): Unit {
        val actual: AmountParts = AmountText.split("124950", Locale.US)
        assertEquals("124950", actual.whole)
        assertEquals("", actual.cents)
    }

    @Test
    fun split_usesFormatLocaleWhenDefaultDiffers(): Unit {
        val formatLocale: Locale = Locale.GERMANY
        val previous: Locale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            val formatted: String = MoneyFormats.formatAbsolute(13633240L, "INR", formatLocale)
            val actual: AmountParts = AmountText.split(formatted, formatLocale)
            val wrong: AmountParts = AmountText.split(formatted, Locale.getDefault())
            assertTrue(actual.cents.startsWith(","))
            assertTrue(actual.whole.contains("136"))
            assertEquals(formatted, actual.whole + actual.cents)
            assertNotEquals(actual.cents, wrong.cents)
        } finally {
            Locale.setDefault(previous)
        }
    }
}
