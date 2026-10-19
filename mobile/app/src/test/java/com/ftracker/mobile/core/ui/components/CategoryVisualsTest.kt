package com.ftracker.mobile.core.ui.components

import com.ftracker.mobile.feature.transactions.domain.LedgerCategories
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class CategoryVisualsTest {
    @Test
    fun forId_builtInsExceptOther_areNotTheFallback(): Unit {
        val fallback: CategoryVisual = CategoryVisuals.forId("custom-unknown")
        LedgerCategories.IDS.filter { id: String -> id != "other" }.forEach { id: String ->
            assertNotEquals(fallback, CategoryVisuals.forId(id), id)
        }
        assertEquals(fallback, CategoryVisuals.forId("other"))
    }

    @Test
    fun forId_null_isUncategorised(): Unit {
        assertEquals(CategoryVisuals.UNCATEGORISED, CategoryVisuals.forId(null))
    }
}
