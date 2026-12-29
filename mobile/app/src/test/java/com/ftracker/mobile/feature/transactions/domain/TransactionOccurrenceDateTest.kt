package com.ftracker.mobile.feature.transactions.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TransactionOccurrenceDateTest {
    private val ist: ZoneId = ZoneId.of("Asia/Kolkata")

    @Test
    fun changingDatePreservesKnownIstTimeOfDay(): Unit {
        val existingEpochMs: Long = LocalDateTime.of(2026, 3, 10, 23, 45)
            .atZone(ist)
            .toInstant()
            .toEpochMilli()
        val actualEpochMs: Long = TransactionOccurrenceDate.withDate(
            occurredAtEpochMs = existingEpochMs,
            selectedDate = LocalDate.of(2026, 3, 11),
            isTimeUnknown = false
        )
        val actualDateTime: LocalDateTime = Instant.ofEpochMilli(actualEpochMs)
            .atZone(ist)
            .toLocalDateTime()
        assertEquals(LocalDateTime.of(2026, 3, 11, 23, 45), actualDateTime)
    }

    @Test
    fun changingDateKeepsUnknownTimeAtIstDayStart(): Unit {
        val existingEpochMs: Long = LocalDateTime.of(2026, 3, 10, 18, 30)
            .atZone(ist)
            .toInstant()
            .toEpochMilli()
        val actualEpochMs: Long = TransactionOccurrenceDate.withDate(
            occurredAtEpochMs = existingEpochMs,
            selectedDate = LocalDate.of(2026, 3, 11),
            isTimeUnknown = true
        )
        val actualTime: LocalTime = Instant.ofEpochMilli(actualEpochMs).atZone(ist).toLocalTime()
        assertEquals(LocalTime.MIDNIGHT, actualTime)
    }

    @Test
    fun futureCheckUsesIstCalendarDay(): Unit {
        val nowEpochMs: Long = Instant.parse("2026-03-10T18:31:00Z").toEpochMilli()
        val todayAtIstMidnight: Long = LocalDate.of(2026, 3, 11)
            .atStartOfDay(ist)
            .toInstant()
            .toEpochMilli()
        val tomorrowAtIstMidnight: Long = LocalDate.of(2026, 3, 12)
            .atStartOfDay(ist)
            .toInstant()
            .toEpochMilli()
        assertFalse(TransactionOccurrenceDate.isAfterToday(todayAtIstMidnight, nowEpochMs))
        assertTrue(TransactionOccurrenceDate.isAfterToday(tomorrowAtIstMidnight, nowEpochMs))
    }
}
