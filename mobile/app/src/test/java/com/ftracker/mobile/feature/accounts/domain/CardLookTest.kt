package com.ftracker.mobile.feature.accounts.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class CardLookTest {
    @Test
    fun ofUsesMatchingHexWithoutCaseSensitivity(): Unit {
        assertEquals(CardLook.PLUM, CardLook.of("#8e2c59", "acc-123"))
    }

    @Test
    fun ofPicksStableFallbackForUnknownColor(): Unit {
        val first: CardLook = CardLook.of(null, "acc-stable")
        val second: CardLook = CardLook.of("#FFFFFF", "acc-stable")
        assertEquals(first, second)
        assertEquals(CardLook.entries[kotlin.math.abs("acc-stable".hashCode() % 4)], first)
    }
}
