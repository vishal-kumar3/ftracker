package com.ftracker.mobile.feature.budgets.domain

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BudgetableCategoriesTest {
    @Test
    fun isBudgetableExcludesMoneyInAndTransfers(): Unit {
        assertFalse(BudgetableCategories.isBudgetable("income"))
        assertFalse(BudgetableCategories.isBudgetable("transfer"))
        assertFalse(BudgetableCategories.isBudgetable("refund"))
        assertFalse(BudgetableCategories.isBudgetable("cashback"))
        assertFalse(BudgetableCategories.isBudgetable("repayment"))
        assertTrue(BudgetableCategories.isBudgetable("groceries"))
        assertTrue(BudgetableCategories.isBudgetable("dining"))
        assertTrue(BudgetableCategories.isBudgetable("custom_slug"))
    }
}
