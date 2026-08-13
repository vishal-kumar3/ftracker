package com.ftracker.mobile.feature.notifications.domain

import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals

class InboxFilteredItemsTest {
    private val zone = ZoneOffset.UTC
    private val nowEpochMs: Long = Instant.parse("2026-08-13T12:00:00Z").toEpochMilli()
    private val todayEpochMs: Long = Instant.parse("2026-08-13T08:00:00Z").toEpochMilli()
    private val yesterdayEpochMs: Long = Instant.parse("2026-08-12T08:00:00Z").toEpochMilli()

    @Test
    fun apply_supportedOnlyDropsUnparsed(): Unit {
        val unparsed: TransactionInboxItem = sampleItem(
            alertId = "unparsed",
            hasParsedTransaction = false,
            postedAtEpochMs = todayEpochMs
        )
        val pending: TransactionInboxItem = sampleItem(
            alertId = "pending",
            hasParsedTransaction = true,
            postedAtEpochMs = todayEpochMs
        )
        val actual: List<String> = InboxFilteredItems.apply(
            items = listOf(unparsed, pending),
            filter = InboxListFilter(parseStatus = InboxParseStatus.SUPPORTED),
            nowEpochMs = nowEpochMs,
            zone = zone
        ).map { item -> item.alertId }
        assertEquals(listOf("pending"), actual)
    }

    @Test
    fun apply_unknownAccountKeepsNullAccountId(): Unit {
        val unknown: TransactionInboxItem = sampleItem(
            alertId = "unknown",
            hasParsedTransaction = true,
            postedAtEpochMs = todayEpochMs,
            accountId = null
        )
        val known: TransactionInboxItem = sampleItem(
            alertId = "known",
            hasParsedTransaction = true,
            postedAtEpochMs = todayEpochMs,
            accountId = "acc-1"
        )
        val actual: List<String> = InboxFilteredItems.apply(
            items = listOf(unknown, known),
            filter = InboxListFilter(accountId = ""),
            nowEpochMs = nowEpochMs,
            zone = zone
        ).map { item -> item.alertId }
        assertEquals(listOf("unknown"), actual)
    }

    @Test
    fun apply_todayDropsYesterday(): Unit {
        val today: TransactionInboxItem = sampleItem(
            alertId = "today",
            hasParsedTransaction = true,
            postedAtEpochMs = todayEpochMs
        )
        val yesterday: TransactionInboxItem = sampleItem(
            alertId = "yesterday",
            hasParsedTransaction = true,
            postedAtEpochMs = yesterdayEpochMs
        )
        val actual: List<String> = InboxFilteredItems.apply(
            items = listOf(today, yesterday),
            filter = InboxListFilter(date = InboxDateFilter.Today),
            nowEpochMs = nowEpochMs,
            zone = zone
        ).map { item -> item.alertId }
        assertEquals(listOf("today"), actual)
    }

    @Test
    fun apply_unsupportedOnlyDropsParsed(): Unit {
        val unparsed: TransactionInboxItem = sampleItem(
            alertId = "unparsed",
            hasParsedTransaction = false,
            postedAtEpochMs = todayEpochMs
        )
        val pending: TransactionInboxItem = sampleItem(
            alertId = "pending",
            hasParsedTransaction = true,
            postedAtEpochMs = todayEpochMs
        )
        val actual: List<String> = InboxFilteredItems.apply(
            items = listOf(unparsed, pending),
            filter = InboxListFilter(parseStatus = InboxParseStatus.UNSUPPORTED),
            nowEpochMs = nowEpochMs,
            zone = zone
        ).map { item -> item.alertId }
        assertEquals(listOf("unparsed"), actual)
    }

    @Test
    fun apply_namedAccountKeepsThatAccount(): Unit {
        val hdfc: TransactionInboxItem = sampleItem(
            alertId = "hdfc",
            hasParsedTransaction = true,
            postedAtEpochMs = todayEpochMs,
            accountId = "acc-hdfc"
        )
        val sbi: TransactionInboxItem = sampleItem(
            alertId = "sbi",
            hasParsedTransaction = true,
            postedAtEpochMs = todayEpochMs,
            accountId = "acc-sbi"
        )
        val actual: List<String> = InboxFilteredItems.apply(
            items = listOf(hdfc, sbi),
            filter = InboxListFilter(accountId = "acc-hdfc"),
            nowEpochMs = nowEpochMs,
            zone = zone
        ).map { item -> item.alertId }
        assertEquals(listOf("hdfc"), actual)
    }

    @Test
    fun apply_thisMonthDropsPriorMonth(): Unit {
        val thisMonth: TransactionInboxItem = sampleItem(
            alertId = "august",
            hasParsedTransaction = true,
            postedAtEpochMs = todayEpochMs
        )
        val priorMonth: TransactionInboxItem = sampleItem(
            alertId = "july",
            hasParsedTransaction = true,
            postedAtEpochMs = Instant.parse("2026-07-31T08:00:00Z").toEpochMilli()
        )
        val actual: List<String> = InboxFilteredItems.apply(
            items = listOf(thisMonth, priorMonth),
            filter = InboxListFilter(date = InboxDateFilter.ThisMonth),
            nowEpochMs = nowEpochMs,
            zone = zone
        ).map { item -> item.alertId }
        assertEquals(listOf("august"), actual)
    }

    @Test
    fun reviewQueue_keepsParsedAfterFilter(): Unit {
        val unparsed: TransactionInboxItem = sampleItem(
            alertId = "unparsed",
            hasParsedTransaction = false,
            postedAtEpochMs = todayEpochMs
        )
        val pending: TransactionInboxItem = sampleItem(
            alertId = "pending",
            hasParsedTransaction = true,
            postedAtEpochMs = todayEpochMs
        )
        val actual: List<String> = InboxFilteredItems.reviewQueue(
            items = listOf(unparsed, pending),
            filter = InboxListFilter(),
            nowEpochMs = nowEpochMs,
            zone = zone
        ).map { item -> item.alertId }
        assertEquals(listOf("pending"), actual)
    }

    private fun sampleItem(
        alertId: String,
        hasParsedTransaction: Boolean,
        postedAtEpochMs: Long,
        accountId: String? = null
    ): TransactionInboxItem {
        return TransactionInboxItem(
            alertId = alertId,
            transactionId = if (hasParsedTransaction) "tx-$alertId" else null,
            sourcePackage = "com.bank",
            title = "BANK",
            text = "alert",
            postedAtEpochMs = postedAtEpochMs,
            sourceBankCode = "HDFC",
            type = if (hasParsedTransaction) TransactionType.DEBIT else null,
            amountMinor = if (hasParsedTransaction) 100L else null,
            currencyCode = if (hasParsedTransaction) "INR" else null,
            channel = if (hasParsedTransaction) TransactionChannel.UPI else null,
            instrumentLastDigits = null,
            merchantName = null,
            reference = null,
            confidence = if (hasParsedTransaction) 0.9 else null,
            isReviewed = false,
            isPossibleDuplicate = false,
            hasParsedTransaction = hasParsedTransaction,
            accountId = accountId
        )
    }
}
