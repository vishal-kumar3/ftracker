package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity
import com.ftracker.mobile.feature.accounts.data.local.StatementSummaryEntity

/** Rewards and charges read from one card statement. Null = the statement does not print it. */
data class StatementRewards(
    val cashbackMinor: Long?,
    val pointsEarned: Long?,
    val pointsLabel: String?,
    val interestMinor: Long?,
    val feesMinor: Long?,
    val gstMinor: Long?
)

/** The cost of a card on one statement beside what it gave back. Web mirror: `statementCost` in cardMetrics.ts. */
data class StatementCost(
    /** Interest + fees + GST that the statement prints; null when it prints none of them. */
    val costMinor: Long?,
    /** Cashback + points value; null when neither is known (no cashback figure and no valued points). */
    val rewardsMinor: Long?,
    /** Points were earned but the card has no value per point, so they are left out of [rewardsMinor]. */
    val hasUnvaluedPoints: Boolean
)

data class StatementSummaryUpsert(
    val summary: StatementSummaryEntity,
    /** The EARNED entry to insert, or null when there is nothing new to add. */
    val newRewardEntry: RewardEntryEntity?
)

object StatementSummaries {
    const val MAX_LABEL_CHARS: Int = 32
    const val MAX_POINTS: Long = 100_000_000L
    const val ENTRY_NOTE: String = "From statement"

    /** Throws IllegalArgumentException (a 400 on Sync) for negative or oversized figures. */
    fun validate(rewards: StatementRewards): Unit {
        for (minor: Long? in listOf(rewards.cashbackMinor, rewards.interestMinor, rewards.feesMinor, rewards.gstMinor)) {
            require(minor == null || minor >= 0L) { "statement rewards amounts must be >= 0" }
        }
        require(rewards.pointsEarned == null || rewards.pointsEarned in 0L..MAX_POINTS) {
            "pointsEarned must be 0-$MAX_POINTS"
        }
        require(rewards.pointsLabel == null || rewards.pointsLabel.trim().length <= MAX_LABEL_CHARS) {
            "pointsLabel must be at most $MAX_LABEL_CHARS characters"
        }
    }

    /**
     * One row per card and period end: a re-import overwrites the figures and keeps the id.
     * Points become one EARNED entry dated at the period end (never in the future), created once.
     * ponytail: a re-import never touches an entry it already created, so a user delete sticks and a
     * changed points figure for the same statement is not re-synced. Upgrade: update the linked entry when live.
     * ponytail: a re-import is matched by the exact period end. If a parser fix moves that date for the same
     * statement, it saves a second summary and a second EARNED entry. Upgrade: match by an overlapping period.
     */
    fun upsert(
        existing: StatementSummaryEntity?,
        accountId: String,
        sourceBankCode: String,
        periodStartEpochMs: Long,
        periodEndEpochMs: Long,
        rewards: StatementRewards,
        nowEpochMs: Long,
        newId: () -> String
    ): StatementSummaryUpsert {
        val points: Long = rewards.pointsEarned ?: 0L
        val entry: RewardEntryEntity? = if (existing?.rewardEntryId == null && points > 0L) {
            RewardEntryEntity(
                id = newId(),
                accountId = accountId,
                kind = RewardsSummary.EARNED,
                points = points,
                occurredAtEpochMs = minOf(periodEndEpochMs, nowEpochMs),
                note = ENTRY_NOTE,
                createdAtEpochMs = nowEpochMs,
                updatedAtEpochMs = nowEpochMs,
                deletedAtEpochMs = null
            )
        } else {
            null
        }
        val summary: StatementSummaryEntity = StatementSummaryEntity(
            id = existing?.id ?: newId(),
            accountId = accountId,
            sourceBankCode = sourceBankCode,
            periodStartEpochMs = periodStartEpochMs,
            periodEndEpochMs = periodEndEpochMs,
            cashbackMinor = rewards.cashbackMinor,
            pointsEarned = rewards.pointsEarned,
            pointsLabel = rewards.pointsLabel?.trim()?.ifEmpty { null },
            interestMinor = rewards.interestMinor,
            feesMinor = rewards.feesMinor,
            gstMinor = rewards.gstMinor,
            rewardEntryId = existing?.rewardEntryId ?: entry?.id,
            createdAtEpochMs = existing?.createdAtEpochMs ?: nowEpochMs,
            updatedAtEpochMs = maxOf(nowEpochMs, (existing?.updatedAtEpochMs ?: 0L) + 1L)
        )
        return StatementSummaryUpsert(summary = summary, newRewardEntry = entry)
    }

    /** The statement with the latest period end for this card, or null. */
    fun latestFor(accountId: String, summaries: List<StatementSummaryEntity>): StatementSummaryEntity? =
        summaries.filter { s -> s.accountId == accountId }.maxByOrNull { s -> s.periodEndEpochMs }

    fun costOf(summary: StatementSummaryEntity, pointValueMilliRupees: Int?): StatementCost {
        val charges: List<Long> = listOfNotNull(summary.interestMinor, summary.feesMinor, summary.gstMinor)
        val points: Long = summary.pointsEarned ?: 0L
        val pointsValue: Long? = if (points > 0L && pointValueMilliRupees != null) {
            RewardsSummary.pointsValueMinor(points, pointValueMilliRupees)
        } else {
            null
        }
        val rewards: Long? = if (summary.cashbackMinor == null && pointsValue == null) {
            null
        } else {
            (summary.cashbackMinor ?: 0L) + (pointsValue ?: 0L)
        }
        return StatementCost(
            costMinor = if (charges.isEmpty()) null else charges.sum(),
            rewardsMinor = rewards,
            hasUnvaluedPoints = points > 0L && pointValueMilliRupees == null
        )
    }
}
