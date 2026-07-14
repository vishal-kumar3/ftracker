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
