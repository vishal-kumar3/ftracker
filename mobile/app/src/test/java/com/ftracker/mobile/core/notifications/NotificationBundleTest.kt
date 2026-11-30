package com.ftracker.mobile.core.notifications

import com.ftracker.mobile.core.transactions.ParsedTransaction
import com.ftracker.mobile.core.transactions.RegexTransactionParser
import com.ftracker.mobile.core.transactions.TransactionAlertInput
import kotlin.test.Test
import kotlin.test.assertEquals

class NotificationBundleTest {
    private val parser: RegexTransactionParser = RegexTransactionParser()

    @Test
    fun gmailBundleLinesBecomeOneParsedSpendEach(): Unit {
        val inputLines: List<String> = listOf(
            "slice ₹60 spent on your credit card",
            "Sample Team weekly sync notes",
            "slice ₹26 spent on your credit card"
        )
        val actualInputs: List<TransactionAlertInput> = NotificationBundle.split("0|com.google.android.gm|1|g", "com.google.android.gm", inputLines, 1_000L)
        val actualSpends: List<ParsedTransaction> = actualInputs.mapNotNull { input -> parser.parse(input) }
        assertEquals(3, actualInputs.size)
        assertEquals(listOf(6_000L, 2_600L), actualSpends.map { spend -> spend.amountMinor })
        assertEquals(listOf("SLICE", "SLICE"), actualSpends.map { spend -> spend.sourceBankCode })
    }

    @Test
    fun sourceIdsStayStableWhenTheBundleGrows(): Unit {
        val inputFirst: List<String> = listOf("slice ₹60 spent on your credit card")
        val inputGrown: List<String> = listOf(
            "slice ₹60 spent on your credit card",
            "slice ₹60 spent on your credit card",
            "  "
        )
        val actualFirst: List<TransactionAlertInput> = NotificationBundle.split("k", "p", inputFirst, 1L)
        val actualGrown: List<TransactionAlertInput> = NotificationBundle.split("k", "p", inputGrown, 2L)
        assertEquals(actualFirst.first().sourceId, actualGrown.first().sourceId)
        assertEquals(listOf("k#line0", "k#line1"), actualGrown.map { input -> input.sourceId })
        assertEquals("", actualGrown.first().title)
    }
}
