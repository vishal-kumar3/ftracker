package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity
import com.ftracker.mobile.feature.insights.domain.SpendFilter
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity

data class CardRewards(
    val accountId: String,
    val eligibleSpendMinor: Long,
    val cashbackMinor: Long,
    val pointsEarned: Long,
    val pointsRedeemed: Long,
    val pointsExpired: Long,
    /** Latest BALANCE snapshot plus net entries after it; null when the card has no entries at all. */
    val pointsBalance: Long?,
    /** Null while the card has no value per point ("value unknown"). */
    val earnedValueMinor: Long?,
    val balanceValueMinor: Long?,
    /** (cashback + earned points value) / eligible spend, in basis points. Null with no eligible spend. */
    val returnRateBps: Int?
)

data class CombinedRewards(
    val eligibleSpendMinor: Long,
    val cashbackMinor: Long,
    /** Only cards with a value per point; points are never added as a raw number across cards. */
    val earnedValueMinor: Long,
    val cardsWithoutValue: Int,
    val returnRateBps: Int?
)

object RewardsSummary {
    const val EARNED: String = "EARNED"
    const val REDEEMED: String = "REDEEMED"
    const val EXPIRED: String = "EXPIRED"
    const val BALANCE: String = "BALANCE"
    val KINDS: Set<String> = setOf(EARNED, REDEEMED, EXPIRED, BALANCE)

    fun forCard(
        account: AccountEntity,
        entries: List<RewardEntryEntity>,
        transactions: List<TransactionEntity>,
        startMs: Long,
        endMs: Long,
        nowEpochMs: Long
    ): CardRewards {
        var eligible: Long = 0L
        var cashback: Long = 0L
        for (row: TransactionEntity in transactions) {
            if (row.accountId != account.id || row.occurredAtEpochMs < startMs || row.occurredAtEpochMs >= endMs) {
                continue
            }
            when (SpendFilter.kindOf(row)) {
                SpendFilter.Kind.GROSS -> eligible += row.amountMinor
                SpendFilter.Kind.CASHBACK -> cashback += row.amountMinor
                else -> Unit
            }
        }
        val mine: List<RewardEntryEntity> = entries.filter { e ->
            e.accountId == account.id && e.deletedAtEpochMs == null
        }
        val inPeriod: List<RewardEntryEntity> = mine.filter { e ->
            e.occurredAtEpochMs >= startMs && e.occurredAtEpochMs < endMs
        }
        val earned: Long = inPeriod.filter { e -> e.kind == EARNED }.sumOf { e -> e.points }
        val redeemed: Long = inPeriod.filter { e -> e.kind == REDEEMED }.sumOf { e -> e.points }
        val expired: Long = inPeriod.filter { e -> e.kind == EXPIRED }.sumOf { e -> e.points }
        val balance: Long? = balanceAt(mine, nowEpochMs)
        val value: Int? = account.pointValueMilliRupees
        val earnedValue: Long? = value?.let { v -> pointsValueMinor(earned, v) }
        val numerator: Long = cashback + (earnedValue ?: 0L)
        return CardRewards(
            accountId = account.id,
            eligibleSpendMinor = eligible,
            cashbackMinor = cashback,
            pointsEarned = earned,
            pointsRedeemed = redeemed,
            pointsExpired = expired,
            pointsBalance = balance,
            earnedValueMinor = earnedValue,
            balanceValueMinor = if (balance != null && value != null) pointsValueMinor(balance, value) else null,
            returnRateBps = rateBps(numerator, eligible)
        )
    }

    fun combine(cards: List<CardRewards>): CombinedRewards {
        val eligible: Long = cards.sumOf { c -> c.eligibleSpendMinor }
        val cashback: Long = cards.sumOf { c -> c.cashbackMinor }
        val value: Long = cards.sumOf { c -> c.earnedValueMinor ?: 0L }
        return CombinedRewards(
            eligibleSpendMinor = eligible,
            cashbackMinor = cashback,
            earnedValueMinor = value,
            cardsWithoutValue = cards.count { c -> c.earnedValueMinor == null && c.pointsEarned > 0L },
            returnRateBps = rateBps(cashback + value, eligible)
        )
    }

    /** Latest BALANCE snapshot at or before [nowEpochMs], plus net entries after it. */
    internal fun balanceAt(entries: List<RewardEntryEntity>, nowEpochMs: Long): Long? {
        val live: List<RewardEntryEntity> = entries.filter { e -> e.occurredAtEpochMs <= nowEpochMs }
        if (live.isEmpty()) {
            return null
        }
        val snapshot: RewardEntryEntity? = live.filter { e -> e.kind == BALANCE }.maxByOrNull { e -> e.occurredAtEpochMs }
        var total: Long = snapshot?.points ?: 0L
        for (e: RewardEntryEntity in live) {
            if (e.kind == BALANCE || (snapshot != null && e.occurredAtEpochMs <= snapshot.occurredAtEpochMs)) {
                continue
            }
            total += if (e.kind == EARNED) e.points else -e.points
        }
        return total.coerceAtLeast(0L)
    }

    /** points × milli-rupees per point = paise / 10. Rounds half down to a whole paisa. */
    internal fun pointsValueMinor(points: Long, milliRupeesPerPoint: Int): Long =
        (points * milliRupeesPerPoint.toLong()) / 10L

    private fun rateBps(numeratorMinor: Long, eligibleMinor: Long): Int? {
        if (eligibleMinor <= 0L) {
            return null
        }
        return ((numeratorMinor * 10_000L) / eligibleMinor).toInt()
    }
}
