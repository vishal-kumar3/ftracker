package com.ftracker.mobile.feature.transactions.domain

object LedgerCategories {
    val IDS: List<String> = listOf(
        "dining",
        "groceries",
        "transport",
        "shopping",
        "bills",
        "health",
        "entertainment",
        "transfer",
        "income",
        "other",
        "refund",
        "cashback",
        "repayment"
    )

    fun spinnerIds(
        selectedId: String?,
        catalogIds: List<String> = IDS
    ): List<String> {
        if (selectedId.isNullOrBlank() || selectedId in catalogIds) {
            return catalogIds
        }
        return catalogIds + selectedId
    }

    fun label(categoryId: String): String {
        return categoryId.replaceFirstChar { ch -> ch.uppercaseChar() }
    }
}
