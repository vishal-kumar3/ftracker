package com.ftracker.mobile.feature.rules.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MerchantRuleMatcherTest {
    @Test
    fun matchCategory_matchesContainsCaseInsensitively(): Unit {
        val rules: List<MerchantRuleRow> = listOf(
            MerchantRuleRow(
                id = "1",
                merchantContains = "dominos",
                categoryId = "dining",
                updatedAtEpochMs = 1L
            )
        )
        assertEquals("dining", MerchantRuleMatcher.matchCategory("DominoS India", rules))
        assertNull(MerchantRuleMatcher.matchCategory("Pizza Hut", rules))
        assertNull(MerchantRuleMatcher.matchCategory(null, rules))
    }

    @Test
    fun matchCategory_firstMatchingRuleWinsAndSkipsBlankNeedle(): Unit {
        val rules: List<MerchantRuleRow> = listOf(
            MerchantRuleRow(
                id = "blank",
                merchantContains = "  ",
                categoryId = "other",
                updatedAtEpochMs = 1L
            ),
            MerchantRuleRow(
                id = "first",
                merchantContains = "ola",
                categoryId = "transport",
                updatedAtEpochMs = 1L
            ),
            MerchantRuleRow(
                id = "second",
                merchantContains = "ola cabs",
                categoryId = "shopping",
                updatedAtEpochMs = 1L
            )
        )
        assertEquals("transport", MerchantRuleMatcher.matchCategory("OLA-CABS", rules))
    }

    @Test
    fun matchCategory_counterpartyRuleWinsBeforeSubstringRules(): Unit {
        val rules: List<MerchantRuleRow> = listOf(
            MerchantRuleRow("sub", "shop", "shopping", 1L),
            MerchantRuleRow("cp", "ignored-name", "dining", 2L, "cp-1")
        )
        assertEquals("dining", MerchantRuleMatcher.matchCategory("Shop", rules, "cp-1"))
        assertEquals("shopping", MerchantRuleMatcher.matchCategory("Shop", rules, "cp-2"))
    }
}
