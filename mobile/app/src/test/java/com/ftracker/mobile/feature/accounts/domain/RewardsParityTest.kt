package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Phone and web agree on web/src/lib/analytics/rewards.fixture.json. */
class RewardsParityTest {
    @Test
    fun phoneMatchesSharedRewardsFixture(): Unit {
        val fixture: Fixture = Json { ignoreUnknownKeys = true }
            .decodeFromString<Fixture>(File("../../web/src/lib/analytics/rewards.fixture.json").readText())
        val rows: List<TransactionEntity> = fixture.rows.map { r ->
            TransactionEntity(
                id = r.id, sourceAlertId = "alert-${r.id}", sourceBankCode = "TEST", type = r.type,
                amountMinor = r.amountMinor, currencyCode = "INR", channel = "CARD", instrumentType = "CREDIT_CARD",
                instrumentLastDigits = "1234", merchantName = null, reference = null, availableBalanceMinor = null,
                confidence = 1.0, occurredAtEpochMs = r.occurredAtEpochMs, createdAtEpochMs = 1L, updatedAtEpochMs = 1L,
                deletedAtEpochMs = r.deletedAtEpochMs, isReviewed = true,
                possibleDuplicateOfId = if (r.isPossibleDuplicate) "twin-${r.id}" else null, categoryId = "other",
                accountId = r.accountId, transferCounterpartyAccountId = null, tagsJson = TransactionTags.encode(r.tags)
            )
        }
        val entries: List<RewardEntryEntity> = fixture.entries.map { e ->
            RewardEntryEntity(
                id = e.id, accountId = e.accountId, kind = e.kind, points = e.points,
                occurredAtEpochMs = e.occurredAtEpochMs, note = null, createdAtEpochMs = 1L, updatedAtEpochMs = 1L,
                deletedAtEpochMs = e.deletedAtEpochMs
            )
        }
        val cards: List<CardRewards> = fixture.accounts.map { a ->
            RewardsSummary.forCard(account(a), entries, rows, fixture.startMs, fixture.endMs, fixture.nowEpochMs)
        }
        assertEquals(fixture.expected.cards, cards.map { c ->
            ExpectedCard(
                c.accountId, c.eligibleSpendMinor, c.cashbackMinor, c.pointsEarned, c.pointsRedeemed,
                c.pointsExpired, c.pointsBalance, c.earnedValueMinor, c.balanceValueMinor, c.returnRateBps
            )
        })
        val combined: CombinedRewards = RewardsSummary.combine(cards)
        assertEquals(
            fixture.expected.combined,
            ExpectedCombined(
                combined.eligibleSpendMinor, combined.cashbackMinor, combined.earnedValueMinor,
                combined.cardsWithoutValue, combined.returnRateBps
            )
        )
    }

    private fun account(a: FixtureAccount): AccountEntity = AccountEntity(
        id = a.id, displayName = "Test ${a.id}", kind = a.kind, bankCode = "TEST", lastDigits = "1234",
        currencyCode = "INR", creditLimitMinor = 100_000_00L, rewardBaseBps = null, rewardCategoryJson = null,
        colorHex = null, isArchived = false, isApproved = true, createdAtEpochMs = 1L, updatedAtEpochMs = 1L,
        deletedAtEpochMs = null, pointValueMilliRupees = a.pointValueMilliRupees
    )

    @Serializable
    private data class Fixture(
        val nowEpochMs: Long,
        val startMs: Long,
        val endMs: Long,
        val accounts: List<FixtureAccount>,
        val entries: List<FixtureEntry>,
        val rows: List<FixtureRow>,
        val expected: Expected
    )

    @Serializable
    private data class FixtureAccount(val id: String, val kind: String, val pointValueMilliRupees: Int?)

    @Serializable
    private data class FixtureEntry(
        val id: String, val accountId: String, val kind: String, val points: Long,
        val occurredAtEpochMs: Long, val deletedAtEpochMs: Long?
    )

    @Serializable
    private data class FixtureRow(
        val id: String, val accountId: String, val type: String, val amountMinor: Long,
        val occurredAtEpochMs: Long, val tags: List<String>, val isPossibleDuplicate: Boolean,
        val deletedAtEpochMs: Long?
    )

    @Serializable
    private data class Expected(val cards: List<ExpectedCard>, val combined: ExpectedCombined)

    @Serializable
    private data class ExpectedCard(
        val accountId: String, val eligibleSpendMinor: Long, val cashbackMinor: Long, val pointsEarned: Long,
        val pointsRedeemed: Long, val pointsExpired: Long, val pointsBalance: Long?, val earnedValueMinor: Long?,
        val balanceValueMinor: Long?, val returnRateBps: Int?
    )

    @Serializable
    private data class ExpectedCombined(
        val eligibleSpendMinor: Long, val cashbackMinor: Long, val earnedValueMinor: Long,
        val cardsWithoutValue: Int, val returnRateBps: Int?
    )
}
