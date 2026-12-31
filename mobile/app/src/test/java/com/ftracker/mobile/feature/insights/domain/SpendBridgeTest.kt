package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpendBridgeTest {
    private fun row(
        id: String, type: String, amount: Long, tags: List<String> = emptyList(),
        account: String = "a", reviewed: Boolean = true, dup: String? = null, at: Long = 1_000L
    ): TransactionEntity = TransactionEntity(
        id = id, sourceAlertId = "alert-$id", sourceBankCode = "HDFC", type = type, amountMinor = amount,
        currencyCode = "INR", channel = "UPI", instrumentType = "CREDIT_CARD", instrumentLastDigits = "1234",
        merchantName = "Sample Mart", reference = null, availableBalanceMinor = null, confidence = 1.0,
        occurredAtEpochMs = at, createdAtEpochMs = at, updatedAtEpochMs = at, deletedAtEpochMs = null,
        isReviewed = reviewed, possibleDuplicateOfId = dup, categoryId = "shopping", accountId = account,
        transferCounterpartyAccountId = null, tagsJson = TransactionTags.encode(tags)
    )

    private fun bridge(rows: List<TransactionEntity>, hide: Boolean = false, scope: SpendScope = SpendScope.Combined) =
        SpendBridge.compute(rows, emptyList(), scope, 0L, 10_000L, hide)

    @Test
    fun noTagsMeansMoneyOutIsGrossAndRefundsStillNet(): Unit {
        val b: SpendBridge = bridge(
            listOf(row("1", "DEBIT", 1_000), row("2", "DEBIT", 500), row("3", "CREDIT", 200, listOf("refund")),
                row("4", "CREDIT", 900))
        )
        assertEquals(listOf(1_500L, 1_500L, 1_300L), listOf(b.moneyOutMinor, b.grossMinor, b.netMinor))
        assertEquals(0L, b.ownTransferMinor + b.billPaymentMinor + b.investmentMinor + b.splitPaybackMinor)
    }

    @Test
    fun eachKindLeavesOrStaysInTheRightLines(): Unit {
        val rows: List<TransactionEntity> = listOf(
            row("own", "DEBIT", 100, listOf(MoneyKindTags.OWN_TRANSFER)),
            row("bill", "DEBIT", 200, listOf("bill_payment")),
            row("inv", "DEBIT", 400, listOf(MoneyKindTags.INVESTMENT)),
            row("one", "DEBIT", 800, listOf(MoneyKindTags.ONE_OFF)),
            row("plain", "DEBIT", 1_600),
            row("split", "CREDIT", 50, listOf(MoneyKindTags.SPLIT_PAYBACK))
        )
        val kept: SpendBridge = bridge(rows)
        assertEquals(3_100L, kept.moneyOutMinor)
        assertEquals(2_800L, kept.grossMinor) // inv + one + plain; own and bill leave
        assertEquals(2_750L, kept.netMinor)
        assertEquals(800L, kept.oneOffMinor)
        assertEquals(1_950L, kept.everydayMinor)
        val hidden: SpendBridge = bridge(rows, hide = true)
        assertEquals(400L, hidden.investmentMinor)
        assertEquals(2_400L, hidden.grossMinor)
        assertEquals(2_350L, hidden.netMinor)
        assertEquals(1_550L, hidden.everydayMinor)
    }

    @Test
    fun ownTransferBeatsInvestmentAndNeverCountsAsSpend(): Unit {
        val r: TransactionEntity = row("x", "DEBIT", 700, listOf(MoneyKindTags.INVESTMENT, MoneyKindTags.OWN_TRANSFER))
        assertEquals(SpendFilter.Kind.NONE, SpendFilter.kindOf(r))
        assertEquals(0L, SpendFilter.contributionMinor(r))
        assertEquals(700L, bridge(listOf(r)).ownTransferMinor)
    }

    @Test
    fun splitPaybackNetsOnlyWhenTaggedAndUntaggedCreditsAreIgnored(): Unit {
        assertEquals(-50L, SpendFilter.contributionMinor(row("s", "CREDIT", 50, listOf(MoneyKindTags.SPLIT_PAYBACK))))
        assertEquals(0L, SpendFilter.contributionMinor(row("u", "CREDIT", 50)))
    }

    @Test
    fun existingRefundCashbackRepaymentBehaviourIsUnchanged(): Unit {
        assertEquals(0L, SpendFilter.contributionMinor(row("r", "DEBIT", 9, listOf("repayment"))))
        assertEquals(-9L, SpendFilter.contributionMinor(row("c", "CREDIT", 9, listOf("cashback"))))
        assertEquals(-9L, SpendFilter.contributionMinor(row("f", "CREDIT", 9, listOf("refund"))))
        assertEquals(0L, SpendFilter.contributionMinor(row("p", "DEBIT", 9, reviewed = true, dup = "twin")))
    }

    @Test
    fun combinedDoesNotDoubleCountACardPurchaseAndItsBillPayment(): Unit {
        val rows: List<TransactionEntity> = listOf(
            row("purchase", "DEBIT", 3_000, account = "card"),
            row("bill", "DEBIT", 3_000, listOf("bill_payment"), account = "bank")
        )
        val b: SpendBridge = bridge(rows)
        assertEquals(6_000L, b.moneyOutMinor)
        assertEquals(3_000L, b.grossMinor)
        assertEquals(3_000L, b.billPaymentMinor)
        assertEquals(0L, bridge(rows, scope = SpendScope.Account("bank")).grossMinor)
    }

    @Test
    fun autoOneOffNeedsHistoryAFloorAndNoCorrection(): Unit {
        val history: List<TransactionEntity> = (1..5).map { i -> row("h$i", "DEBIT", 100_000L) }
        val big: TransactionEntity = row("big", "DEBIT", 600_000)
        val median: Long? = SpendBridge.medianDebitMinor(history + big, emptyList(), SpendScope.Combined, false)
        assertEquals(100_000L, median)
        assertTrue(SpendBridge.isOneOff(big, median))
        assertFalse(SpendBridge.isOneOff(row("under", "DEBIT", 499_999), 1L)) // below the floor
        assertNull(SpendBridge.medianDebitMinor(history.take(4), emptyList(), SpendScope.Combined, false))
        // "Not a one-off" wins over the auto flag; tagging one_off again brings it back.
        val unmarked: List<String> = MoneyKindTags.apply(emptyList(), emptySet(), wasOneOff = true)
        assertEquals(listOf(MoneyKindTags.NOT_ONE_OFF), unmarked)
        assertFalse(SpendBridge.isOneOff(row("u", "DEBIT", 600_000, unmarked), median))
        val again: List<String> = MoneyKindTags.apply(unmarked, setOf(MoneyKindTags.ONE_OFF), wasOneOff = false)
        assertEquals(listOf(MoneyKindTags.ONE_OFF), again)
        assertTrue(SpendBridge.isOneOff(row("a", "DEBIT", 1, again), median))
        val b: SpendBridge = bridge(history + big)
        assertEquals(600_000L, b.oneOffMinor)
        assertEquals(500_000L, b.everydayMinor)
    }

    @Test
    fun applyKeepsOtherTagsAndOnlyAddsNotOneOffWhenAutoFlagged(): Unit {
        // Money kinds go first so the 8-tag cap cannot drop them.
        assertEquals(
            listOf(MoneyKindTags.INVESTMENT, "refund"),
            MoneyKindTags.apply(listOf("refund", MoneyKindTags.OWN_TRANSFER), setOf(MoneyKindTags.INVESTMENT), false)
        )
    }

    @Test
    fun applyKeepsMoneyKindsWhenTheRowAlreadyHasEightTags(): Unit {
        val full: List<String> = (1..8).map { i -> "t$i" }
        assertEquals(
            listOf(MoneyKindTags.INVESTMENT) + (1..7).map { i -> "t$i" },
            MoneyKindTags.apply(full, setOf(MoneyKindTags.INVESTMENT), false)
        )
        assertEquals(
            listOf(MoneyKindTags.NOT_ONE_OFF) + (1..7).map { i -> "t$i" },
            MoneyKindTags.apply(full, emptySet(), wasOneOff = true)
        )
    }

    @Test
    fun correctionOnlyTouchesOneOffWhenThatBoxChanged(): Unit {
        // Auto-flagged row: ticking Investment leaves the one-off automatic.
        assertEquals(
            listOf(MoneyKindTags.INVESTMENT),
            MoneyKindTags.applyCorrection(emptyList(), setOf(MoneyKindTags.INVESTMENT, MoneyKindTags.ONE_OFF),
                wasOneOff = true, oneOffChanged = false)
        )
        // Unticking the auto-flagged one-off stores the correction.
        assertEquals(
            listOf(MoneyKindTags.NOT_ONE_OFF),
            MoneyKindTags.applyCorrection(emptyList(), emptySet(), wasOneOff = true, oneOffChanged = true)
        )
        // An explicit one_off tag is kept when another kind changes.
        assertEquals(
            listOf(MoneyKindTags.INVESTMENT, MoneyKindTags.ONE_OFF),
            MoneyKindTags.applyCorrection(listOf(MoneyKindTags.ONE_OFF), setOf(MoneyKindTags.INVESTMENT, MoneyKindTags.ONE_OFF),
                wasOneOff = true, oneOffChanged = false)
        )
        // Saving with nothing changed on an auto-flagged row writes nothing new.
        assertEquals(
            emptyList<String>(),
            MoneyKindTags.applyCorrection(emptyList(), setOf(MoneyKindTags.ONE_OFF), wasOneOff = true, oneOffChanged = false)
        )
    }

    @Test
    fun investmentDebitsAreNotAutoFlaggedButAnExplicitOneOffTagStillCounts(): Unit {
        val history: List<TransactionEntity> = (1..5).map { i -> row("h$i", "DEBIT", 100_000) }
        val median: Long? = SpendBridge.medianDebitMinor(history, emptyList(), SpendScope.Combined, false)
        assertEquals(100_000L, median)
        assertTrue(SpendBridge.isOneOff(row("plain", "DEBIT", 900_000), median))
        assertFalse(SpendBridge.isOneOff(row("sip", "DEBIT", 900_000, listOf(MoneyKindTags.INVESTMENT)), median))
        assertFalse(SpendBridge.isOneOff(row("move", "DEBIT", 900_000, listOf(MoneyKindTags.OWN_TRANSFER)), median))
        assertTrue(SpendBridge.isOneOff(row("tagged", "DEBIT", 900_000, listOf(MoneyKindTags.INVESTMENT, MoneyKindTags.ONE_OFF)), median))
        val b: SpendBridge = bridge(history + row("sip", "DEBIT", 900_000, listOf(MoneyKindTags.INVESTMENT)))
        assertEquals(0L, b.oneOffMinor)
    }

    @Test
    fun notRecurringTargetIsTheNewestRowWithRoomForATag(): Unit {
        val full: List<String> = (1..TransactionTags.MAX_TAGS).map { n: Int -> "t$n" }
        val older: TransactionEntity = row("older", "DEBIT", 100, at = 1_000L)
        val newestFull: TransactionEntity = row("newest", "DEBIT", 100, full, at = 3_000L)
        val middle: TransactionEntity = row("middle", "DEBIT", 100, at = 2_000L)
        assertEquals("middle", MoneyKindTags.notRecurringTarget(listOf(older, newestFull, middle))?.id)
        assertNull(MoneyKindTags.notRecurringTarget(listOf(newestFull)))
    }

    @Test
    fun hidingInvestmentsPersistsInTheStoredChoice(): Unit {
        val stored: SpendChoice = SpendChoice.fromStored("this_month", null, null, "previous", null, null, true, null, true)
        assertTrue(stored.hideInvestments)
        assertFalse(SpendChoice.fromStored(null, null, null, null, null, null, null).hideInvestments)
    }

    @Test
    fun transferRowsAreAnInformationalNoteAndNeverChangeTheMath(): Unit {
        val b: SpendBridge = bridge(
            listOf(row("move", "TRANSFER", 700), row("own", "DEBIT", 200, listOf(MoneyKindTags.OWN_TRANSFER)),
                row("plain", "DEBIT", 300))
        )
        assertEquals(700L, b.transferMinor)
        assertEquals(listOf("move"), b.rows.getValue(BridgeLine.TRANSFER).map { row -> row.id })
        assertEquals(500L, b.moneyOutMinor)
        assertEquals(300L, b.grossMinor)
        assertEquals(300L, b.everydayMinor)
    }
}
