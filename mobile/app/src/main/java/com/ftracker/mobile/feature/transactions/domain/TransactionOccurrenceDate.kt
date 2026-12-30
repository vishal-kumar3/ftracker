package com.ftracker.mobile.feature.transactions.domain

import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

object TransactionOccurrenceDate {
    fun withDate(
        occurredAtEpochMs: Long,
        selectedDate: LocalDate,
        isTimeUnknown: Boolean
    ): Long {
        val existingTime = Instant.ofEpochMilli(occurredAtEpochMs)
            .atZone(SpendPeriod.IST)
            .toLocalTime()
        val selectedTime: LocalTime = if (isTimeUnknown) LocalTime.MIDNIGHT else existingTime
        return selectedDate.atTime(selectedTime)
            .atZone(SpendPeriod.IST)
            .toInstant()
            .toEpochMilli()
    }

    fun isAfterToday(occurredAtEpochMs: Long, nowEpochMs: Long): Boolean {
        val occurredDate: LocalDate = Instant.ofEpochMilli(occurredAtEpochMs)
            .atZone(SpendPeriod.IST)
            .toLocalDate()
        val today: LocalDate = Instant.ofEpochMilli(nowEpochMs)
            .atZone(SpendPeriod.IST)
            .toLocalDate()
        return occurredDate.isAfter(today)
    }
}
