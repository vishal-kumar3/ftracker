package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.feature.accounts.data.local.StatementSummaryEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class StatementSummariesTest {
    private val inputRewards: StatementRewards = StatementRewards(
        cashbackMinor = 2500L,
        pointsEarned = 120L,
        pointsLabel = " monies ",
        interestMinor = null,
        feesMinor = 1000L,
        gstMinor = 180L
    )

    @Test
    fun phoneMatchesSharedStatementCostFixture(): Unit {
        val fixture: Fixture = Json { ignoreUnknownKeys = true }
            .decodeFromString<Fixture>(File("../../web/src/lib/analytics/rewards.fixture.json").readText())
        for (case: CostCase in fixture.statementCosts) {
            val inputSummary: StatementSummaryEntity = summary(
                cashbackMinor = case.summary.cashbackMinor,
                pointsEarned = case.summary.pointsEarned,
                interestMinor = case.summary.interestMinor,
                feesMinor = case.summary.feesMinor,
                gstMinor = case.summary.gstMinor
            )
            val actual: StatementCost = StatementSummaries.costOf(inputSummary, case.pointValueMilliRupees)
            val expected: StatementCost = StatementCost(
                costMinor = case.expected.costMinor,
                rewardsMinor = case.expected.rewardsMinor,
                hasUnvaluedPoints = case.expected.hasUnvaluedPoints
            )
            assertEquals(expected, actual, case.name)
        }
    }

    @Test
    fun firstImportCreatesSummaryAndOneEarnedEntryAtPeriodEnd(): Unit {
        var counter: Int = 0
        val actual: StatementSummaryUpsert = StatementSummaries.upsert(
            existing = null, accountId = "card-a", sourceBankCode = "SLICE", periodStartEpochMs = 100L,
            periodEndEpochMs = 200L, rewards = inputRewards, nowEpochMs = 500L, newId = { "id-${++counter}" }
        )
        val entry = assertNotNull(actual.newRewardEntry)
        assertEquals(RewardsSummary.EARNED, entry.kind)
        assertEquals(120L, entry.points)
        assertEquals(200L, entry.occurredAtEpochMs)
        assertEquals(entry.id, actual.summary.rewardEntryId)
        assertEquals("monies", actual.summary.pointsLabel)
        assertNull(actual.summary.interestMinor)
    }

    @Test
    fun reimportKeepsIdAndDoesNotAddPointsAgain(): Unit {
        val inputExisting: StatementSummaryEntity = summary(
            cashbackMinor = 0L, pointsEarned = 120L, interestMinor = null, feesMinor = null, gstMinor = null
        ).copy(rewardEntryId = "entry-1", updatedAtEpochMs = 900L)
        val actual: StatementSummaryUpsert = StatementSummaries.upsert(
            existing = inputExisting, accountId = "card-a", sourceBankCode = "SLICE", periodStartEpochMs = 100L,
            periodEndEpochMs = 200L, rewards = inputRewards, nowEpochMs = 500L, newId = { "fresh" }
        )
        assertNull(actual.newRewardEntry)
        assertEquals("s1", actual.summary.id)
        assertEquals("entry-1", actual.summary.rewardEntryId)
        assertEquals(2500L, actual.summary.cashbackMinor)
        assertEquals(901L, actual.summary.updatedAtEpochMs)
    }

    @Test
    fun futurePeriodEndIsClampedAndZeroPointsMakeNoEntry(): Unit {
        val future: StatementSummaryUpsert = StatementSummaries.upsert(
            existing = null, accountId = "card-a", sourceBankCode = "HDFC", periodStartEpochMs = 100L,
            periodEndEpochMs = 9_000L, rewards = inputRewards, nowEpochMs = 500L, newId = { "x" }
        )
        assertEquals(500L, future.newRewardEntry?.occurredAtEpochMs)
        val none: StatementSummaryUpsert = StatementSummaries.upsert(
            existing = null, accountId = "card-a", sourceBankCode = "HDFC", periodStartEpochMs = 100L,
            periodEndEpochMs = 200L, rewards = inputRewards.copy(pointsEarned = 0L), nowEpochMs = 500L, newId = { "x" }
        )
        assertNull(none.newRewardEntry)
        assertNull(none.summary.rewardEntryId)
    }

    @Test
    fun validateRejectsNegativeAndOversizedFigures(): Unit {
        assertFailsWith<IllegalArgumentException> {
            StatementSummaries.validate(inputRewards.copy(gstMinor = -1L))
        }
        assertFailsWith<IllegalArgumentException> {
            StatementSummaries.validate(inputRewards.copy(pointsEarned = StatementSummaries.MAX_POINTS + 1L))
        }
        assertFailsWith<IllegalArgumentException> {
            StatementSummaries.validate(inputRewards.copy(pointsLabel = "x".repeat(StatementSummaries.MAX_LABEL_CHARS + 1)))
        }
        StatementSummaries.validate(inputRewards)
    }

    @Test
    fun latestForPicksTheLatestPeriodEndOfThatCard(): Unit {
        val inputRows: List<StatementSummaryEntity> = listOf(
            summary(null, null, null, null, null).copy(id = "old", periodEndEpochMs = 100L),
            summary(null, null, null, null, null).copy(id = "new", periodEndEpochMs = 300L),
            summary(null, null, null, null, null).copy(id = "other", accountId = "card-b", periodEndEpochMs = 900L)
        )
        assertEquals("new", StatementSummaries.latestFor("card-a", inputRows)?.id)
        assertNull(StatementSummaries.latestFor("card-c", inputRows))
    }

    private fun summary(
        cashbackMinor: Long?,
        pointsEarned: Long?,
        interestMinor: Long?,
        feesMinor: Long?,
        gstMinor: Long?
    ): StatementSummaryEntity = StatementSummaryEntity(
        id = "s1", accountId = "card-a", sourceBankCode = "SLICE", periodStartEpochMs = 100L,
        periodEndEpochMs = 200L, cashbackMinor = cashbackMinor, pointsEarned = pointsEarned, pointsLabel = null,
        interestMinor = interestMinor, feesMinor = feesMinor, gstMinor = gstMinor, rewardEntryId = null,
        createdAtEpochMs = 1L, updatedAtEpochMs = 1L
    )

    @Serializable
    private data class Fixture(val statementCosts: List<CostCase>)

    @Serializable
    private data class CostCase(
        val name: String,
        val summary: CostSummary,
        val pointValueMilliRupees: Int?,
        val expected: CostExpected
    )

    @Serializable
    private data class CostSummary(
        val cashbackMinor: Long?,
        val pointsEarned: Long?,
        val interestMinor: Long?,
        val feesMinor: Long?,
        val gstMinor: Long?
    )

    @Serializable
    private data class CostExpected(val costMinor: Long?, val rewardsMinor: Long?, val hasUnvaluedPoints: Boolean)
}
