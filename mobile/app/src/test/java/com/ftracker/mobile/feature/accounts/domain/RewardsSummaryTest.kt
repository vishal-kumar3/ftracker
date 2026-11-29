package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RewardsSummaryTest {
    @Test
    fun returnRateCountsCashbackAndValuedPointsOverEligibleSpend(): Unit {
        val account: AccountEntity = card(pointValueMilliRupees = 250)
        val rows: List<TransactionEntity> = listOf(
            txn("a", "DEBIT", 1_000_00L),
            txn("b", "CREDIT", 10_00L, tags = "[\"cashback\"]"),
            txn("c", "DEBIT", 500_00L, accountId = "other")
        )
        val entries: List<RewardEntryEntity> = listOf(entry("e1", "EARNED", 400L, at = 20L))
        val r: CardRewards = RewardsSummary.forCard(account, entries, rows, 0L, 100L, 100L)
        assertEquals(1_000_00L, r.eligibleSpendMinor)
        assertEquals(10_00L, r.cashbackMinor)
        assertEquals(100_00L, r.earnedValueMinor)
        assertEquals(1_100, r.returnRateBps)
    }

    @Test
    fun unknownPointValueKeepsPointsOutOfTheRate(): Unit {
        val r: CardRewards = RewardsSummary.forCard(
            card(null), listOf(entry("e1", "EARNED", 400L, at = 20L)),
            listOf(txn("a", "DEBIT", 1_000_00L)), 0L, 100L, 100L
        )
        assertNull(r.earnedValueMinor)
        assertEquals(0, r.returnRateBps)
        assertEquals(400L, r.pointsBalance)
    }

    @Test
    fun balanceIsLatestSnapshotPlusLaterEntries(): Unit {
        val mine: List<RewardEntryEntity> = listOf(
            entry("e0", "EARNED", 900L, at = 5L),
            entry("e1", "BALANCE", 1_000L, at = 10L),
            entry("e2", "EARNED", 200L, at = 20L),
            entry("e3", "REDEEMED", 500L, at = 30L)
        )
        assertEquals(700L, RewardsSummary.balanceAt(mine, 100L))
        assertNull(RewardsSummary.balanceAt(emptyList(), 100L))
    }

    @Test
    fun combinedNeverAddsRawPointsAndFlagsCardsWithoutValue(): Unit {
        val valued: CardRewards = CardRewards("a", 100_00L, 1_00L, 10, 0, 0, 10, 5_00L, 5_00L, 600)
        val unvalued: CardRewards = CardRewards("b", 100_00L, 0L, 50, 0, 0, 50, null, null, 0)
        val c: CombinedRewards = RewardsSummary.combine(listOf(valued, unvalued))
        assertEquals(6_00L, c.cashbackMinor + c.earnedValueMinor)
        assertEquals(1, c.cardsWithoutValue)
        assertEquals(300, c.returnRateBps)
    }

    private fun card(pointValueMilliRupees: Int?): AccountEntity = AccountEntity(
        id = "acc-1", displayName = "Test card", kind = "CREDIT_CARD", bankCode = "HDFC", lastDigits = "1234",
        currencyCode = "INR", creditLimitMinor = 100_000_00L, rewardBaseBps = null, rewardCategoryJson = null,
        colorHex = null, isArchived = false, isApproved = true, createdAtEpochMs = 1L, updatedAtEpochMs = 1L,
        deletedAtEpochMs = null, pointValueMilliRupees = pointValueMilliRupees
    )

    private fun entry(id: String, kind: String, points: Long, at: Long): RewardEntryEntity = RewardEntryEntity(
        id = id, accountId = "acc-1", kind = kind, points = points, occurredAtEpochMs = at, note = null,
        createdAtEpochMs = at, updatedAtEpochMs = at, deletedAtEpochMs = null
    )

    private fun txn(id: String, type: String, amountMinor: Long, accountId: String = "acc-1", tags: String? = null): TransactionEntity =
        TransactionEntity(
            id = id, sourceAlertId = "alert-$id", sourceBankCode = "HDFC", type = type, amountMinor = amountMinor,
            currencyCode = "INR", channel = "UPI", instrumentType = "CREDIT_CARD", instrumentLastDigits = "1234",
            merchantName = null, reference = null, availableBalanceMinor = null, confidence = 1.0,
            occurredAtEpochMs = 10L, createdAtEpochMs = 10L, updatedAtEpochMs = 10L, deletedAtEpochMs = null,
            isReviewed = true, possibleDuplicateOfId = null, categoryId = null, accountId = accountId,
            tagsJson = tags, transferCounterpartyAccountId = null
        )
}
