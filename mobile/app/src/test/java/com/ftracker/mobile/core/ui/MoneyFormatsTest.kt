package com.ftracker.mobile.core.ui

import com.ftracker.mobile.core.transactions.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import java.util.Locale

class MoneyFormatsTest {
    @Test
    fun formatAbsolute_formatsInrAmount(): Unit {
        val actual: String = MoneyFormats.formatAbsolute(
            amountMinor = 125000L,
            currencyCode = "INR",
            locale = Locale.US
        )
        assertTrue(actual.contains("1,250"))
    }

    @Test
    fun formatAbsolute_isExactBeyondDoublePrecision(): Unit {
        // 2^53 + 1 paise: a Double cannot hold it, so the old path printed ...992.00 instead of ...993.00 paise.
        val actual: String = MoneyFormats.formatAbsolute(9_007_199_254_740_993L, "INR", Locale.US)
        assertTrue(actual.endsWith("90,071,992,547,409.93"), actual)
        assertTrue(MoneyFormats.formatAbsolute(1L, "INR", Locale.US).endsWith("0.01"))
        assertTrue(MoneyFormats.formatAbsolute(0L, "INR", Locale.US).endsWith("0.00"))
    }

    @Test
    fun formatSignedAmount_prefixesDebitAndCredit(): Unit {
        val debit: String = MoneyFormats.formatSignedAmount(
            amountMinor = 10000L,
            currencyCode = "INR",
            type = TransactionType.DEBIT,
            locale = Locale.US
        )
        val credit: String = MoneyFormats.formatSignedAmount(
            amountMinor = 10000L,
            currencyCode = "INR",
            type = TransactionType.CREDIT,
            locale = Locale.US
        )
        assertTrue(debit.startsWith("−"))
        assertTrue(credit.startsWith("+"))
        assertEquals(
            MoneyFormats.formatAbsolute(10000L, "INR", Locale.US),
            debit.removePrefix("−")
        )
    }
}
