package com.ftracker.mobile.feature.accounts.domain

import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
        assertEquals(CardLook.entries["acc-stable".hashCode().mod(CardLook.entries.size)], first)
    }

    @Test
    fun leastUsedPicksAnUnusedLookInEnumOrder(): Unit {
        assertEquals(CardLook.INK, CardLook.leastUsed(emptyList()))
        assertEquals(CardLook.PLUM, CardLook.leastUsed(listOf(CardLook.INK, CardLook.TEAL)))
        assertEquals(CardLook.EMBER, CardLook.leastUsed(listOf(CardLook.INK, CardLook.PLUM, CardLook.TEAL)))
        assertEquals(CardLook.INK, CardLook.leastUsed(CardLook.entries))
    }

    @Test
    fun everyLookKeepsWhiteTextAtLeastAA(): Unit {
        CardLook.entries.forEach { look ->
            assertTrue("${look.name} ${look.hex}", whiteContrast(look.hex) >= 4.5)
        }
    }

    @Test
    fun lookHexesAreUnique(): Unit {
        assertEquals(CardLook.entries.size, CardLook.entries.map { look -> look.hex.uppercase() }.toSet().size)
    }

    private fun whiteContrast(hex: String): Double {
        val linear: List<Double> = hex.removePrefix("#").chunked(2).map { part ->
            val channel: Double = part.toInt(16) / 255.0
            if (channel <= 0.03928) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)
        }
        val luminance: Double = 0.2126 * linear[0] + 0.7152 * linear[1] + 0.0722 * linear[2]
        return 1.05 / (luminance + 0.05)
    }
}
