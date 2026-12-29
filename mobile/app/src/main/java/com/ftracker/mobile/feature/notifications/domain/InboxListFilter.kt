package com.ftracker.mobile.feature.notifications.domain

import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

enum class InboxParseStatus {
    ALL,
    SUPPORTED,
    UNSUPPORTED,
    READY,
    NOT_SURE,
    UNREAD
}

sealed interface InboxDateFilter {
    data object AnyTime : InboxDateFilter
    data object Today : InboxDateFilter
    data object Last7Days : InboxDateFilter
    data object ThisMonth : InboxDateFilter
    data class Custom(
        val startInclusiveEpochMs: Long,
        val endExclusiveEpochMs: Long
    ) : InboxDateFilter
}

data class InboxListFilter(
    val parseStatus: InboxParseStatus = InboxParseStatus.ALL,
    val accountId: String? = null,
    val date: InboxDateFilter = InboxDateFilter.AnyTime
) {
    val isActive: Boolean
        get() = parseStatus != InboxParseStatus.ALL ||
            accountId != null ||
            date != InboxDateFilter.AnyTime
}

object InboxFilteredItems {
    fun apply(
        items: List<TransactionInboxItem>,
        filter: InboxListFilter,
        nowEpochMs: Long,
        zone: ZoneId
    ): List<TransactionInboxItem> {
        return items
            .filter { item -> matchesParse(item, filter.parseStatus) }
            .filter { item -> matchesAccount(item, filter.accountId) }
            .filter { item -> matchesDate(item.postedAtEpochMs, filter.date, nowEpochMs, zone) }
    }

    fun reviewQueue(
        items: List<TransactionInboxItem>,
        filter: InboxListFilter,
        nowEpochMs: Long,
        zone: ZoneId
    ): List<TransactionInboxItem> {
        return apply(items, filter, nowEpochMs, zone).filter { item -> item.hasParsedTransaction }
    }

    private fun matchesParse(item: TransactionInboxItem, status: InboxParseStatus): Boolean {
        return when (status) {
            InboxParseStatus.ALL -> true
            InboxParseStatus.SUPPORTED -> item.hasParsedTransaction
            InboxParseStatus.UNSUPPORTED -> !item.hasParsedTransaction
            InboxParseStatus.READY -> item.hasParsedTransaction &&
                !item.isPossibleDuplicate &&
                (item.confidence ?: 1.0) >= READY_CONFIDENCE &&
                !item.merchantName.isNullOrBlank()
            InboxParseStatus.NOT_SURE -> item.hasParsedTransaction &&
                (item.isPossibleDuplicate ||
                    (item.confidence ?: 1.0) < READY_CONFIDENCE ||
                    item.merchantName.isNullOrBlank())
            InboxParseStatus.UNREAD -> !item.hasParsedTransaction
        }
    }

    private fun matchesAccount(item: TransactionInboxItem, accountId: String?): Boolean {
        if (accountId == null) {
            return true
        }
        if (accountId.isEmpty()) {
            return item.accountId == null
        }
        return item.accountId == accountId
    }

    private fun matchesDate(
        postedAtEpochMs: Long,
        filter: InboxDateFilter,
        nowEpochMs: Long,
        zone: ZoneId
    ): Boolean {
        return when (filter) {
            InboxDateFilter.AnyTime -> true
            InboxDateFilter.Today -> {
                val today: LocalDate = localDate(nowEpochMs, zone)
                localDate(postedAtEpochMs, zone) == today
            }
            InboxDateFilter.Last7Days -> {
                val start: Long = startOfDayEpochMs(localDate(nowEpochMs, zone).minusDays(6), zone)
                postedAtEpochMs >= start
            }
            InboxDateFilter.ThisMonth -> {
                val nowDate: LocalDate = localDate(nowEpochMs, zone)
                val posted: LocalDate = localDate(postedAtEpochMs, zone)
                posted.year == nowDate.year && posted.month == nowDate.month
            }
            is InboxDateFilter.Custom -> {
                postedAtEpochMs >= filter.startInclusiveEpochMs &&
                    postedAtEpochMs < filter.endExclusiveEpochMs
            }
        }
    }

    private fun localDate(epochMs: Long, zone: ZoneId): LocalDate {
        return Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
    }

    private fun startOfDayEpochMs(date: LocalDate, zone: ZoneId): Long {
        val start: ZonedDateTime = date.atStartOfDay(zone)
        return start.toInstant().toEpochMilli()
    }

    private const val READY_CONFIDENCE: Double = 0.70
}
