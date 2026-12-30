package com.ftracker.mobile.feature.home.domain

import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.LedgerCategories
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

object HomeLedgerItems {
    fun forCurrentMonth(
        transactions: List<TransactionEntity>,
        query: String,
        nowEpochMs: Long,
        zoneId: ZoneId = SpendPeriod.IST,
        categoryLabels: Map<String, String> = emptyMap()
    ): List<TransactionEntity> {
        val nowDate: LocalDate = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate()
        val startMs: Long = nowDate.withDayOfMonth(1)
            .atStartOfDay(zoneId)
            .toInstant()
            .toEpochMilli()
        val endMs: Long = nowDate.withDayOfMonth(1)
            .plusMonths(1)
            .atStartOfDay(zoneId)
            .toInstant()
            .toEpochMilli()
        return forPeriod(transactions, query, startMs, endMs, categoryLabels)
    }

    fun monthsWithRows(transactions: List<TransactionEntity>): List<YearMonth> =
        transactions.asSequence()
            .filter { row -> row.isReviewed && row.deletedAtEpochMs == null }
            .map { row -> YearMonth.from(Instant.ofEpochMilli(row.occurredAtEpochMs).atZone(SpendPeriod.IST)) }
            .distinct()
            .sortedDescending()
            .toList()

    /** Reviewed rows in [startMs, endMs), newest first. */
    fun forPeriod(
        transactions: List<TransactionEntity>,
        query: String,
        startMs: Long,
        endMs: Long,
        categoryLabels: Map<String, String> = emptyMap()
    ): List<TransactionEntity> {
        val needle: String = query.trim().lowercase()
        return transactions
            .asSequence()
            .filter { row ->
                row.isReviewed &&
                    row.deletedAtEpochMs == null &&
                    row.occurredAtEpochMs >= startMs &&
                    row.occurredAtEpochMs < endMs &&
                    matchesQuery(row, needle, categoryLabels)
            }
            .sortedByDescending { row -> row.occurredAtEpochMs }
            .toList()
    }

    private fun matchesQuery(
        row: TransactionEntity,
        needle: String,
        categoryLabels: Map<String, String>
    ): Boolean {
        if (needle.isEmpty()) {
            return true
        }
        val merchant: String = row.merchantName.orEmpty().lowercase()
        val note: String = row.note.orEmpty().lowercase()
        val categoryId: String = row.categoryId.orEmpty().lowercase()
        val categoryLabel: String = row.categoryId
            ?.let { id -> categoryLabels[id] ?: LedgerCategories.label(id) }
            .orEmpty()
            .lowercase()
        val amountQuery: String = needle.replace("₹", "").replace(",", "").trim()
        val amountMatches: Boolean = amountQuery.toBigDecimalOrNull()?.let { rupees ->
            runCatching { rupees.movePointRight(2).longValueExact() == row.amountMinor }.getOrDefault(false)
        } ?: false
        return merchant.contains(needle) ||
            note.contains(needle) ||
            categoryId.contains(needle) ||
            categoryLabel.contains(needle) ||
            amountMatches
    }
}
