package com.ftracker.mobile.feature.transactions.domain

data class CategoryUsage(
    val categoryId: String,
    val uses: Int,
    val lastUsedAtEpochMs: Long
)

fun interface CategoryUsageSource {
    suspend fun usageSince(sinceEpochMs: Long): List<CategoryUsage>
}

object CategoryUsageRanking {
    const val WINDOW_MS: Long = 90L * 24L * 60L * 60L * 1000L

    // Stable sort: ties and unused categories keep catalog order, so a new user sees the default.
    fun rank(categories: List<LedgerCategory>, usage: List<CategoryUsage>): List<LedgerCategory> {
        val byId: Map<String, CategoryUsage> = usage.associateBy { row -> row.categoryId }
        return categories.sortedWith(
            compareByDescending<LedgerCategory> { category -> byId[category.id]?.uses ?: 0 }
                .thenByDescending { category -> byId[category.id]?.lastUsedAtEpochMs ?: Long.MIN_VALUE }
        )
    }
}
