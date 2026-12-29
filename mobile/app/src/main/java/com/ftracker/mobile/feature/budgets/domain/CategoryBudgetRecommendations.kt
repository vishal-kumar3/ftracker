package com.ftracker.mobile.feature.budgets.domain

import com.ftracker.mobile.feature.insights.domain.SpendFilter
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import java.time.YearMonth

object CategoryBudgetRecommendations {
    fun usualSpendMinor(rows: List<TransactionEntity>, nowEpochMs: Long): Map<String, Long> {
        val currentMonth: YearMonth = YearMonth.from(SpendPeriod.istDate(nowEpochMs))
        val sampleMonths: Set<YearMonth> = (1L..3L).map { monthsAgo: Long ->
            currentMonth.minusMonths(monthsAgo)
        }.toSet()
        val totals: MutableMap<String, MutableMap<YearMonth, Long>> = mutableMapOf()
        for (row: TransactionEntity in rows) {
            val categoryId: String = row.categoryId ?: continue
            if (row.amountMinor <= 0L || SpendFilter.kindOf(row) != SpendFilter.Kind.GROSS) {
                continue
            }
            val month: YearMonth = YearMonth.from(SpendPeriod.istDate(row.occurredAtEpochMs))
            if (month !in sampleMonths) {
                continue
            }
            val byMonth: MutableMap<YearMonth, Long> = totals.getOrPut(categoryId) { mutableMapOf() }
            byMonth[month] = (byMonth[month] ?: 0L) + row.amountMinor
        }
        return totals.mapValues { (_, byMonth: MutableMap<YearMonth, Long>) ->
            byMonth.values.sum() / byMonth.size
        }
    }
}
