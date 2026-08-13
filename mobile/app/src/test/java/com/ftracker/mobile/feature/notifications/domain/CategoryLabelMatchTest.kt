package com.ftracker.mobile.feature.notifications.domain

import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CategoryLabelMatchTest {
    private val dining: LedgerCategory = sample("dining", "Dining")
    private val groceries: LedgerCategory = sample("groceries", "Groceries")
    private val catalog: List<LedgerCategory> = listOf(dining, groceries)

    @Test
    fun exact_matchesIgnoreCase(): Unit {
        val actual: LedgerCategory? = CategoryLabelMatch.exact(catalog, "  dining ")
        assertEquals(dining, actual)
    }

    @Test
    fun exact_blankOrUnknownReturnsNull(): Unit {
        assertNull(CategoryLabelMatch.exact(catalog, "   "))
        assertNull(CategoryLabelMatch.exact(catalog, "Pets"))
    }

    @Test
    fun containing_emptyQueryReturnsAll(): Unit {
        val actual: List<LedgerCategory> = CategoryLabelMatch.containing(catalog, "")
        assertEquals(catalog, actual)
    }

    @Test
    fun containing_filtersSubstringIgnoreCase(): Unit {
        val actual: List<LedgerCategory> = CategoryLabelMatch.containing(catalog, "GROC")
        assertEquals(listOf(groceries), actual)
    }

    @Test
    fun containing_noMatchIsEmpty(): Unit {
        val actual: List<LedgerCategory> = CategoryLabelMatch.containing(catalog, "Pets")
        assertTrue(actual.isEmpty())
    }

    private fun sample(id: String, label: String): LedgerCategory {
        return LedgerCategory(
            id = id,
            label = label,
            position = 0,
            isBuiltIn = true,
            updatedAtEpochMs = 0L
        )
    }
}
