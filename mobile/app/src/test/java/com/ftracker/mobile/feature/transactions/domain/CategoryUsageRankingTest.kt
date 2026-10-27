package com.ftracker.mobile.feature.transactions.domain

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class CategoryUsageRankingTest {
    private val catalog: List<LedgerCategory> = listOf("dining", "groceries", "transport", "shopping").mapIndexed { index, id ->
        LedgerCategory(id = id, label = id, position = index, isBuiltIn = true, updatedAtEpochMs = 0L)
    }

    @Test
    fun rank_usesDesc_thenLastUsedDesc_thenCatalogOrder(): Unit {
        val inputUsage: List<CategoryUsage> = listOf(
            CategoryUsage("shopping", uses = 2, lastUsedAtEpochMs = 100L),
            CategoryUsage("transport", uses = 2, lastUsedAtEpochMs = 200L),
            CategoryUsage("groceries", uses = 1, lastUsedAtEpochMs = 300L)
        )
        val actual: List<String> = CategoryUsageRanking.rank(catalog, inputUsage).map { row -> row.id }
        assertEquals(listOf("transport", "shopping", "groceries", "dining"), actual)
    }

    @Test
    fun rank_zeroUsage_keepsCatalogOrder(): Unit {
        val actual: List<String> = CategoryUsageRanking.rank(catalog, emptyList()).map { row -> row.id }
        assertEquals(listOf("dining", "groceries", "transport", "shopping"), actual)
    }

    @Test
    fun usageSource_fakeReceivesNinetyDayWindow(): Unit = runTest {
        var actualSince: Long = -1L
        val fake: CategoryUsageSource = CategoryUsageSource { since: Long ->
            actualSince = since
            listOf(CategoryUsage("dining", uses = 1, lastUsedAtEpochMs = since))
        }
        val inputNow: Long = 100L * 24L * 60L * 60L * 1000L
        val actual: List<CategoryUsage> = fake.usageSince(inputNow - CategoryUsageRanking.WINDOW_MS)
        assertEquals(10L * 24L * 60L * 60L * 1000L, actualSince)
        assertEquals("dining", actual.single().categoryId)
    }
}
