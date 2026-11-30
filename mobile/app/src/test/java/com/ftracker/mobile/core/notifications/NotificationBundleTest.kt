package com.ftracker.mobile.core.notifications

import com.ftracker.mobile.core.transactions.ParsedTransaction
import com.ftracker.mobile.core.transactions.RegexTransactionParser
import com.ftracker.mobile.core.transactions.TransactionAlertInput
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class NotificationBundleTest {
    private val parser: RegexTransactionParser = RegexTransactionParser()

    @Test
    fun gmailBundleLinesBecomeOneParsedSpendEach(): Unit {
        val inputLines: List<String> = listOf(
            "slice ₹60 spent on your credit card",
            "Sample Team weekly sync notes",
            "slice ₹26 spent on your credit card"
        )
        val actualInputs: List<TransactionAlertInput> =
            NotificationBundle.split("0|com.google.android.gm|1|g", 1_000L, "com.google.android.gm", inputLines, 1_000L)
        val actualSpends: List<ParsedTransaction> = actualInputs.mapNotNull { input -> parser.parse(input) }
        assertEquals(3, actualInputs.size)
        assertEquals(listOf(6_000L, 2_600L), actualSpends.map { spend -> spend.amountMinor })
        assertEquals(listOf("SLICE", "SLICE"), actualSpends.map { spend -> spend.sourceBankCode })
    }

    @Test
    fun sourceIdsStayStableWhileTheBundleGrows(): Unit {
        val epochs: BundleEpochs = BundleEpochs()
        val inputFirst: List<String> = listOf("slice ₹60 spent on your credit card")
        val inputGrown: List<String> = listOf(
            "slice ₹60 spent on your credit card",
            "slice ₹60 spent on your credit card",
            "  "
        )
        val actualFirst: List<TransactionAlertInput> = NotificationBundle.split("k", epochs.epochFor("k", 1L), "p", inputFirst, 1L)
        val actualGrown: List<TransactionAlertInput> = NotificationBundle.split("k", epochs.epochFor("k", 2L), "p", inputGrown, 2L)
        assertEquals(actualFirst.first().sourceId, actualGrown.first().sourceId)
        assertEquals(listOf("k#1#line0", "k#1#line1"), actualGrown.map { input -> input.sourceId })
        assertEquals("", actualGrown.first().title)
    }

    @Test
    fun aLaterBundleUnderTheSameKeyGetsNewIds(): Unit {
        val epochs: BundleEpochs = BundleEpochs()
        val inputLines: List<String> = listOf("slice ₹60 spent on your credit card")
        val actualFirst: TransactionAlertInput = NotificationBundle.split("k", epochs.epochFor("k", 1L), "p", inputLines, 1L).single()
        epochs.clear("k")
        val actualLater: TransactionAlertInput = NotificationBundle.split("k", epochs.epochFor("k", 9_000_000L), "p", inputLines, 9_000_000L).single()
        assertNotEquals(actualFirst.sourceId, actualLater.sourceId)
    }

    @Test
    fun summaryIsSplitOnlyWithLinesAndNoEmailShowingOnItsOwn(): Unit {
        assertTrue(NotificationBundle.shouldSplit(isGroupSummary = true, lineCount = 2, hasActiveChildren = false))
        assertFalse(NotificationBundle.shouldSplit(isGroupSummary = true, lineCount = 2, hasActiveChildren = true))
        assertFalse(NotificationBundle.shouldSplit(isGroupSummary = true, lineCount = 0, hasActiveChildren = false))
        assertFalse(NotificationBundle.shouldSplit(isGroupSummary = false, lineCount = 2, hasActiveChildren = false))
    }
}
