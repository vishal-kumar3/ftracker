package com.ftracker.mobile.feature.transactions.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class CategoryIdsTest {
    @Test
    fun fromLabel_slugsAndDisambiguates(): Unit {
        val inputShop: String = "My Shop"
        val actualShop: String = CategoryIds.fromLabel(inputShop, emptySet())
        val expectedShop: String = "my_shop"
        assertEquals(expectedShop, actualShop)
        val inputCollision: String = "My Shop"
        val actualCollision: String = CategoryIds.fromLabel(inputCollision, setOf("my_shop"))
        val expectedCollision: String = "my_shop_2"
        assertEquals(expectedCollision, actualCollision)
        val inputBlank: String = "   "
        val actualBlank: String = CategoryIds.fromLabel(inputBlank, emptySet())
        val expectedBlank: String = "category"
        assertEquals(expectedBlank, actualBlank)
        val inputTakenBlank: String = "!!!"
        val actualTakenBlank: String = CategoryIds.fromLabel(inputTakenBlank, setOf("category"))
        val expectedTakenBlank: String = "category_2"
        assertEquals(expectedTakenBlank, actualTakenBlank)
    }
}
