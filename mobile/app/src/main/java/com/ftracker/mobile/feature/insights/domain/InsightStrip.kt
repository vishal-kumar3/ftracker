package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class InsightKind { CHANGE, ONE_OFF, NEW_HABIT, RECURRING }

/**
 * One line of the Home insight strip. Amounts are positive paise. [rowIds] are the transactions behind it.
 * CHANGE: [amountMinor] is the signed change, [causeMinor] the top merchant's share of it. ONE_OFF: sum and
 * [count]. NEW_HABIT: total and [count]. RECURRING: last amount, [cadenceDays], [dateEpochMs] = next expected day.
 */
data class Insight(
    val kind: InsightKind,
    val merchantKey: String?,
    val amountMinor: Long,
    val causeMinor: Long,
    val count: Int,
    val cadenceDays: Int,
    val dateEpochMs: Long,
    val rowIds: List<String>
)

/**
 * Picks 3-5 insights in priority order: change with cause, one-offs, new habits (up to 2), upcoming recurring.
 * A kind with nothing to say is skipped, so the strip can be empty. Web mirror: `insightStrip.ts`.
 * Budget pace and card due are not here; Home already shows them as their own sections.
 */
object InsightStrip {
    const val MAX_INSIGHTS: Int = 5
    const val MAX_NEW_HABITS: Int = 2
    const val NEW_HABIT_MIN_ROWS: Int = 3
    const val RECURRING_MIN_OCCURRENCES: Int = 3
    const val RECURRING_LOOKAHEAD_DAYS: Int = 7

    /** Cadence in days with the gap range (inclusive) every gap must fall in. */
    private val CADENCES: List<Triple<Int, Int, Int>> = listOf(
        Triple(7, 5, 9), Triple(30, 25, 35), Triple(91, 80, 102), Triple(365, 345, 385)
    )

    fun pick(
        rows: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        scope: SpendScope,
        period: SpendPeriod,
        result: SpendComparisonResult,
        bridge: SpendBridge,
        nowEpochMs: Long,
        hideInvestments: Boolean = false
    ): List<Insight> {
        val today: LocalDate = SpendPeriod.istDate(nowEpochMs)
        val windowEndMs: Long = minOf(
            period.endEpochMs, today.plusDays(1).atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()
        )
        val spends: List<TransactionEntity> = rows
            .filter { row -> scope.includes(row, accounts) && SpendFilter.kindOf(row, hideInvestments) == SpendFilter.Kind.GROSS }
            .sortedWith(compareBy({ row -> row.occurredAtEpochMs }, { row -> row.id }))
        val inWindow: List<TransactionEntity> = spends
            .filter { row -> row.occurredAtEpochMs >= period.startEpochMs && row.occurredAtEpochMs < windowEndMs }
        val out: MutableList<Insight> = mutableListOf()
        change(result, inWindow)?.let { insight: Insight -> out.add(insight) }
        oneOff(bridge)?.let { insight: Insight -> out.add(insight) }
        out.addAll(newHabits(inWindow, result))
        if (today < period.endDateExclusive) {
            recurring(spends, today, nowEpochMs)?.let { insight: Insight -> out.add(insight) }
        }
        return out.take(MAX_INSIGHTS)
    }

    private fun change(result: SpendComparisonResult, inWindow: List<TransactionEntity>): Insight? {
        if (result.deltaMinor == 0L) {
            return null
        }
        val cause: CauseDelta<String>? = result.topMerchantCauses.firstOrNull { c ->
            c.key != SpendBreakdown.UNKNOWN_MERCHANT && (c.deltaMinor > 0L) == (result.deltaMinor > 0L)
        }
        return Insight(
            kind = InsightKind.CHANGE,
            merchantKey = cause?.key,
            amountMinor = result.deltaMinor,
            causeMinor = cause?.deltaMinor ?: 0L,
            count = 0,
            cadenceDays = 0,
            dateEpochMs = 0L,
            rowIds = if (cause == null) emptyList() else inWindow
                .filter { row -> SpendBreakdown.merchantKey(row.merchantName) == cause.key }.map { row -> row.id }
        )
    }

    private fun oneOff(bridge: SpendBridge): Insight? {
        val flagged: List<TransactionEntity> = bridge.rows.getValue(BridgeLine.ONE_OFF)
            .sortedWith(compareBy({ row -> row.occurredAtEpochMs }, { row -> row.id }))
        val biggest: TransactionEntity = flagged.maxByOrNull { row -> row.amountMinor } ?: return null
        return Insight(
            kind = InsightKind.ONE_OFF,
            merchantKey = SpendBreakdown.merchantKey(biggest.merchantName),
            amountMinor = bridge.oneOffMinor,
            causeMinor = 0L,
            count = flagged.size,
            cadenceDays = 0,
            dateEpochMs = biggest.occurredAtEpochMs,
            rowIds = flagged.map { row -> row.id }
        )
    }

    private fun newHabits(inWindow: List<TransactionEntity>, result: SpendComparisonResult): List<Insight> {
        return inWindow
            .groupBy { row -> SpendBreakdown.merchantKey(row.merchantName) }
            .filter { (key: String, group: List<TransactionEntity>) ->
                key != SpendBreakdown.UNKNOWN_MERCHANT && group.size >= NEW_HABIT_MIN_ROWS &&
                    (result.comparison.byMerchant[key] ?: 0L) == 0L
            }
            .map { (key: String, group: List<TransactionEntity>) ->
                Insight(
                    kind = InsightKind.NEW_HABIT, merchantKey = key, amountMinor = group.sumOf { row -> row.amountMinor },
                    causeMinor = 0L, count = group.size, cadenceDays = 0, dateEpochMs = 0L,
                    rowIds = group.map { row -> row.id }
                )
            }
            .sortedWith(compareByDescending<Insight> { insight -> insight.amountMinor }.thenBy { insight -> insight.merchantKey })
            .take(MAX_NEW_HABITS)
    }

    /** A merchant seen on 3+ days whose every gap fits one cadence, and whose next expected day is within a week. */
    private fun recurring(spends: List<TransactionEntity>, today: LocalDate, nowEpochMs: Long): Insight? {
        val candidates: List<Insight> = spends
            .filter { row -> row.occurredAtEpochMs <= nowEpochMs }
            .groupBy { row -> SpendBreakdown.merchantKey(row.merchantName) }
            .filterKeys { key: String -> key != SpendBreakdown.UNKNOWN_MERCHANT }
            .mapNotNull { (key: String, group: List<TransactionEntity>) ->
                val lastPerDay: List<TransactionEntity> = group
                    .groupBy { row -> SpendPeriod.istDate(row.occurredAtEpochMs) }
                    .toSortedMap().values.map { sameDay -> sameDay.last() }
                if (lastPerDay.size < RECURRING_MIN_OCCURRENCES) {
                    return@mapNotNull null
                }
                val days: List<LocalDate> = lastPerDay.map { row -> SpendPeriod.istDate(row.occurredAtEpochMs) }
                val gaps: List<Long> = days.zipWithNext { a: LocalDate, b: LocalDate -> ChronoUnit.DAYS.between(a, b) }
                val cadence: Int = CADENCES.firstOrNull { (_, lo: Int, hi: Int) -> gaps.all { gap -> gap in lo..hi } }
                    ?.first ?: return@mapNotNull null
                val next: LocalDate = days.last().plusDays(cadence.toLong())
                val away: Long = ChronoUnit.DAYS.between(today, next)
                if (away < 0L || away > RECURRING_LOOKAHEAD_DAYS) {
                    return@mapNotNull null
                }
                Insight(
                    kind = InsightKind.RECURRING, merchantKey = key, amountMinor = lastPerDay.last().amountMinor,
                    causeMinor = 0L, count = lastPerDay.size, cadenceDays = cadence,
                    dateEpochMs = next.atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli(),
                    rowIds = lastPerDay.map { row -> row.id }
                )
            }
        return candidates.sortedWith(compareBy<Insight> { insight -> insight.dateEpochMs }.thenBy { insight -> insight.merchantKey })
            .firstOrNull()
    }
}
