package com.ftracker.mobile.feature.spends.presentation

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.home.domain.HomeLedgerItems
import com.ftracker.mobile.feature.home.domain.PeriodSpend
import com.ftracker.mobile.feature.insights.domain.MoneyKindTags
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import com.ftracker.mobile.feature.transactions.presentation.OwnTransfers
import java.time.LocalDate
import java.time.YearMonth

sealed interface SpendsRange {
    data class Month(val month: YearMonth) : SpendsRange
    data object Last30Days : SpendsRange
    data class Dates(val start: LocalDate, val endInclusive: LocalDate) : SpendsRange
}

enum class SpendsKind {
    EVERYDAY,
    ONE_OFF,
    MONEY_IN,
    MOVED,
    INVESTMENT
}

data class SpendsFilters(
    val range: SpendsRange,
    val accountId: String? = null,
    val cashOnly: Boolean = false,
    val categoryId: String? = null,
    val kind: SpendsKind? = null
)

data class SpendsSection(
    val date: LocalDate?,
    val month: YearMonth?,
    val rows: List<TransactionEntity>,
    val spendMinor: Long
)

data class SpendsListResult(
    val sections: List<SpendsSection>,
    val monthsWithRows: List<YearMonth>,
    val rowCount: Int,
    val spendMinor: Long,
    val transferRowCount: Int = 0
) {
    /** Which search subtitle to show: a spend total, only transfers matched, or rows that count as nothing. */
    val searchSummary: SpendsSearchSummary
        get() = when {
            spendMinor > 0L || rowCount == 0 -> SpendsSearchSummary.SPEND
            transferRowCount == rowCount -> SpendsSearchSummary.TRANSFERS_ONLY
            else -> SpendsSearchSummary.NOT_COUNTED
        }
}

enum class SpendsSearchSummary { SPEND, TRANSFERS_ONLY, NOT_COUNTED }

object SpendsListBuilder {
    fun build(
        transactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        categories: List<LedgerCategory>,
        query: String,
        filters: SpendsFilters,
        nowEpochMs: Long
    ): SpendsListResult {
        val categoryLabels: Map<String, String> = categories.associate { category ->
            category.id to category.label
        }
        val hasQuery: Boolean = query.isNotBlank()
        val range: SpendPeriod = filters.range.toPeriod(nowEpochMs)
        val searched: List<TransactionEntity> = HomeLedgerItems.forPeriod(
            transactions = transactions,
            query = query,
            startMs = if (hasQuery) Long.MIN_VALUE else range.startEpochMs,
            endMs = if (hasQuery) Long.MAX_VALUE else range.endEpochMs,
            categoryLabels = categoryLabels
        )
        val rows: List<TransactionEntity> = searched.filter { row ->
            matchesAccount(row, filters) &&
                (filters.categoryId == null || row.categoryId == filters.categoryId) &&
                (filters.kind == null || matchesKind(row, filters.kind))
        }
        val sectionRows: List<Pair<SpendsSectionKey, List<TransactionEntity>>> = if (hasQuery) {
            rows.groupBy { row -> SpendsSectionKey(month = YearMonth.from(SpendPeriod.istDate(row.occurredAtEpochMs))) }
                .toList()
                .sortedByDescending { (key, _) -> key.month }
        } else {
            rows.groupBy { row -> SpendsSectionKey(date = SpendPeriod.istDate(row.occurredAtEpochMs)) }
                .toList()
                .sortedByDescending { (key, _) -> key.date }
        }
        val sections: List<SpendsSection> = sectionRows.map { (key, groupedRows) ->
            val period: SpendPeriod = key.date?.let { date ->
                SpendPeriod.CustomRange(date, date.plusDays(1))
            } ?: key.month?.let { month -> SpendPeriod.CalendarMonth(month.year, month.monthValue) }
                ?: range
            SpendsSection(
                date = key.date,
                month = key.month,
                rows = groupedRows,
                spendMinor = PeriodSpend.fullPeriodSpendMinor(
                    transactions = groupedRows,
                    accounts = accounts,
                    period = period
                )
            )
        }
        val totalMinor: Long = if (hasQuery && rows.isNotEmpty()) {
            val firstMonth: YearMonth = YearMonth.from(
                rows.minOf { row -> SpendPeriod.istDate(row.occurredAtEpochMs) }
            )
            val lastMonth: YearMonth = YearMonth.from(
                rows.maxOf { row -> SpendPeriod.istDate(row.occurredAtEpochMs) }
            )
            PeriodSpend.fullPeriodSpendMinor(
                transactions = rows,
                accounts = accounts,
                period = SpendPeriod.CustomRange(firstMonth.atDay(1), lastMonth.plusMonths(1).atDay(1))
            )
        } else {
            if (hasQuery) 0L else PeriodSpend.fullPeriodSpendMinor(
                transactions = rows,
                accounts = accounts,
                period = range
            )
        }
        return SpendsListResult(
            sections = sections,
            monthsWithRows = HomeLedgerItems.monthsWithRows(transactions),
            rowCount = rows.size,
            spendMinor = totalMinor,
            transferRowCount = rows.count { row -> OwnTransfers.isTransfer(row) }
        )
    }

    private fun matchesAccount(row: TransactionEntity, filters: SpendsFilters): Boolean = when {
        filters.cashOnly -> row.accountId == null
        filters.accountId != null -> row.accountId == filters.accountId
        else -> true
    }

    private fun matchesKind(row: TransactionEntity, kind: SpendsKind): Boolean {
        val tags: List<String> = TransactionTags.decode(row.tagsJson)
        return when (kind) {
            SpendsKind.EVERYDAY -> row.type == "DEBIT" &&
                MoneyKindTags.ONE_OFF !in tags &&
                MoneyKindTags.INVESTMENT !in tags &&
                MoneyKindTags.OWN_TRANSFER !in tags &&
                !MoneyKindTags.isBillPayment(tags)
            SpendsKind.ONE_OFF -> MoneyKindTags.ONE_OFF in tags
            SpendsKind.MONEY_IN -> row.type == "CREDIT"
            SpendsKind.MOVED -> row.type == "TRANSFER" ||
                MoneyKindTags.OWN_TRANSFER in tags ||
                MoneyKindTags.isBillPayment(tags)
            SpendsKind.INVESTMENT -> MoneyKindTags.INVESTMENT in tags
        }
    }

    private fun SpendsRange.toPeriod(nowEpochMs: Long): SpendPeriod = when (this) {
        is SpendsRange.Month -> SpendPeriod.CalendarMonth(month.year, month.monthValue)
        SpendsRange.Last30Days -> SpendPeriod.rollingEndingToday(30, nowEpochMs)
        is SpendsRange.Dates -> SpendPeriod.CustomRange(start, endInclusive.plusDays(1))
    }

    private data class SpendsSectionKey(
        val date: LocalDate? = null,
        val month: YearMonth? = null
    )
}
