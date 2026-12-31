package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

sealed interface ComparisonBasis {
    data class Single(val period: SpendPeriod) : ComparisonBasis

    /** Average of the given equivalent periods (e.g. last 3 months). */
    data class Average(val periods: List<SpendPeriod>) : ComparisonBasis
}

data class CauseDelta<K>(
    val key: K,
    val currentMinor: Long,
    val comparisonMinor: Long,
    val deltaMinor: Long
)

data class SpendComparisonResult(
    val current: SpendBreakdown,
    val comparison: SpendBreakdown,
    val deltaMinor: Long,
    val currentDays: Int,
    val comparisonDays: Int,
    val currentPerDayMinor: Long,
    val comparisonPerDayMinor: Long,
    val isClamped: Boolean,
    /** True when a clamp applied or the two day counts differ: UI must show days and per-day. */
    val showPerDay: Boolean,
    val topCategoryCauses: List<CauseDelta<String?>>,
    val topMerchantCauses: List<CauseDelta<String>>,
    val allMerchantCauses: List<CauseDelta<String>>,
    val comparisonHasData: Boolean
)

object SpendComparison {
    private const val TOP: Int = 3

    fun compare(
        rows: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        scope: SpendScope,
        current: SpendPeriod,
        comparison: ComparisonBasis,
        nowEpochMs: Long,
        sameDayToDate: Boolean = true,
        hideInvestments: Boolean = false
    ): SpendComparisonResult {
        val today: LocalDate = SpendPeriod.istDate(nowEpochMs)
        val isOpen: Boolean = today < current.endDateExclusive
        val elapsedDays: Int = if (isOpen) {
            (ChronoUnit.DAYS.between(current.startDate, today) + 1)
                .toInt().coerceIn(0, current.dayCount)
        } else {
            current.dayCount
        }
        val curEndMs: Long = current.startDate.plusDays(elapsedDays.toLong())
            .atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()
        val cur: SpendBreakdown = SpendBreakdown.compute(
            rows, accounts, scope, current.startEpochMs, curEndMs, hideInvestments
        )
        val periods: List<SpendPeriod> = when (comparison) {
            is ComparisonBasis.Single -> listOf(comparison.period)
            is ComparisonBasis.Average -> comparison.periods
        }
        require(periods.isNotEmpty()) { "comparison needs at least one period" }
        var clamped: Boolean = false
        var totalDays: Int = 0
        var anyLengthDiffers: Boolean = false
        var comparisonHasData: Boolean = false
        val parts: MutableList<SpendBreakdown> = mutableListOf()
        for (p: SpendPeriod in periods) {
            val days: Int = if (isOpen && sameDayToDate) {
                if (elapsedDays > p.dayCount) clamped = true
                minOf(elapsedDays, p.dayCount)
            } else {
                p.dayCount
            }
            val endMs: Long = p.startDate.plusDays(days.toLong())
                .atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()
            if (!comparisonHasData) {
                comparisonHasData = rows.any { row ->
                    SpendFilter.isCountable(row) && scope.includes(row, accounts) &&
                        row.occurredAtEpochMs >= p.startEpochMs && row.occurredAtEpochMs < endMs
                }
            }
            parts.add(SpendBreakdown.compute(rows, accounts, scope, p.startEpochMs, endMs, hideInvestments))
            totalDays += days
            if (days != elapsedDays) anyLengthDiffers = true
        }
        val n: Int = periods.size
        val cmp: SpendBreakdown = average(parts, n)
        val cmpDays: Int = totalDays / n
        val perDayCur: Long = if (elapsedDays == 0) 0L else cur.netMinor / elapsedDays
        val perDayCmp: Long = if (totalDays == 0) 0L else parts.sumOf { it.netMinor } / totalDays
        return SpendComparisonResult(
            current = cur,
            comparison = cmp,
            deltaMinor = cur.netMinor - cmp.netMinor,
            currentDays = elapsedDays,
            comparisonDays = cmpDays,
            currentPerDayMinor = perDayCur,
            comparisonPerDayMinor = perDayCmp,
            isClamped = clamped,
            showPerDay = clamped || anyLengthDiffers,
            topCategoryCauses = topDeltas(cur.byCategory, cmp.byCategory),
            topMerchantCauses = topDeltas(cur.byMerchant, cmp.byMerchant),
            allMerchantCauses = allDeltas(cur.byMerchant, cmp.byMerchant),
            comparisonHasData = comparisonHasData
        )
    }

    // ponytail: average floors each paise figure; fine for a 3-period average, revisit if exact needed.
    private fun average(parts: List<SpendBreakdown>, n: Int): SpendBreakdown {
        fun <K> merge(maps: List<Map<K, Long>>): Map<K, Long> {
            val out: MutableMap<K, Long> = mutableMapOf()
            for (m: Map<K, Long> in maps) {
                for ((k: K, v: Long) in m) {
                    out[k] = (out[k] ?: 0L) + v
                }
            }
            return out.mapValues { it.value / n }
        }
        return SpendBreakdown(
            grossMinor = parts.sumOf { it.grossMinor } / n,
            refundMinor = parts.sumOf { it.refundMinor } / n,
            cashbackMinor = parts.sumOf { it.cashbackMinor } / n,
            netMinor = parts.sumOf { it.netMinor } / n,
            byCategory = merge(parts.map { it.byCategory }),
            byMerchant = merge(parts.map { it.byMerchant }),
            splitPaybackMinor = parts.sumOf { it.splitPaybackMinor } / n
        )
    }

    private fun <K> topDeltas(cur: Map<K, Long>, cmp: Map<K, Long>): List<CauseDelta<K>> {
        return allDeltas(cur, cmp).take(TOP)
    }

    private fun <K> allDeltas(cur: Map<K, Long>, cmp: Map<K, Long>): List<CauseDelta<K>> {
        val keys: Set<K> = cur.keys + cmp.keys
        return keys
            .map { k: K ->
                val c: Long = cur[k] ?: 0L
                val o: Long = cmp[k] ?: 0L
                CauseDelta(k, c, o, c - o)
            }
            .filter { it.deltaMinor != 0L }
            .sortedWith(
                compareByDescending<CauseDelta<K>> { abs(it.deltaMinor) }
                    .thenBy { it.key?.toString() ?: "" }
            )
    }
}
