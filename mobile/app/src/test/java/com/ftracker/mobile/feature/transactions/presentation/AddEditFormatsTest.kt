package com.ftracker.mobile.feature.transactions.presentation

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class AddEditFormatsTest {
    @Test
    fun rupeesDropsPaiseOnlyWhenWhole(): Unit {
        val india: Locale = Locale.forLanguageTag("en-IN")
        assertEquals("₹486", AddEditFormats.rupees(48_600L, india))
        assertEquals("₹486.50", AddEditFormats.rupees(48_650L, india))
    }

    @Test
    fun selectedCategoryIsNeverHiddenBehindMore(): Unit {
        val ids: List<String> = listOf("a", "b", "c", "d", "e")
        assertEquals(listOf("a", "b", "c"), AddEditFormats.visibleCategoryIds(ids, null))
        assertEquals(listOf("a", "b", "c"), AddEditFormats.visibleCategoryIds(ids, "b"))
        assertEquals(listOf("a", "b", "e"), AddEditFormats.visibleCategoryIds(ids, "e"))
        assertEquals(listOf("a", "b", "c"), AddEditFormats.visibleCategoryIds(ids, "gone"))
    }

    @Test
    fun monthEffectFollowsTheKind(): Unit {
        assertEquals(MonthEffect.COUNTED, AddEditFormats.monthEffect(EditTransactionKind.ONE_OFF))
        assertEquals(MonthEffect.LOWERS, AddEditFormats.monthEffect(EditTransactionKind.REFUND))
        assertEquals(MonthEffect.NOT_COUNTED, AddEditFormats.monthEffect(EditTransactionKind.CARD_BILL_PAYMENT))
    }
}
