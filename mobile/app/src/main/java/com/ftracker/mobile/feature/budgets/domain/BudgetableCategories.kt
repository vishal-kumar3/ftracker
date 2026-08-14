package com.ftracker.mobile.feature.budgets.domain

object BudgetableCategories {
    private val EXCLUDED_IDS: Set<String> = setOf(
        "income",
        "transfer",
        "refund",
        "cashback",
        "repayment"
    )

    fun isBudgetable(categoryId: String): Boolean {
        return categoryId !in EXCLUDED_IDS
    }
}
