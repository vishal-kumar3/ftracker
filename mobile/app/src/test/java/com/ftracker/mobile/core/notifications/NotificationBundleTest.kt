package com.ftracker.mobile.core.notifications

import com.ftracker.mobile.core.transactions.ParsedTransaction
import com.ftracker.mobile.core.transactions.NoiseReason
import com.ftracker.mobile.core.transactions.RegexTransactionParser
import com.ftracker.mobile.core.transactions.TransactionAlertInput
import com.ftracker.mobile.core.transactions.TransactionParseResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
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
        assertTrue(actualInputs.all { input -> input.isBundleLine })
        assertEquals(listOf(6_000L, 2_600L), actualSpends.map { spend -> spend.amountMinor })
        assertEquals(listOf("SLICE", "SLICE"), actualSpends.map { spend -> spend.sourceBankCode })
    }

    @Test
    fun bundleFinancialLineAndWorkLineUseDifferentRoutes(): Unit {
        val inputs: List<TransactionAlertInput> = NotificationBundle.split(
            "0|com.google.android.gm|1|g",
            1_000L,
            "com.google.android.gm",
            listOf("Amazon Pay Rs.350.00 was paid on BLUEMART", "Sample Team weekly sync notes"),
            1_000L
        )
        val walletResult: TransactionParseResult = parser.parseResult(inputs[0])
        val workResult: TransactionParseResult = parser.parseResult(inputs[1])

        assertTrue(walletResult.isFinancialCandidate)
        assertNotNull(walletResult.transaction)
        assertFalse(workResult.isFinancialCandidate)
        assertEquals(NoiseReason.BUNDLE_LINE, workResult.noiseReason)
        assertTrue(workResult.isCapturable)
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
