package com.ftracker.mobile.feature.transactions.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class LedgerCategoriesTest {
    @Test
    fun spinnerIds_keepsCatalogAndAppendsUnknownSelected(): Unit {
        val inputKnown: String = "dining"
        val actualKnown: List<String> = LedgerCategories.spinnerIds(inputKnown)
        val expectedKnown: List<String> = LedgerCategories.IDS
        assertEquals(expectedKnown, actualKnown)
        val inputUnknown: String = "custom-sync"
        val actualUnknown: List<String> = LedgerCategories.spinnerIds(inputUnknown)
        val expectedUnknown: List<String> = LedgerCategories.IDS + "custom-sync"
        assertEquals(expectedUnknown, actualUnknown)
        assertEquals("Dining", LedgerCategories.label("dining"))
        assertEquals(LedgerCategories.IDS, LedgerCategories.spinnerIds(null))
        assertEquals(LedgerCategories.IDS, LedgerCategories.spinnerIds("  "))
    }
}
