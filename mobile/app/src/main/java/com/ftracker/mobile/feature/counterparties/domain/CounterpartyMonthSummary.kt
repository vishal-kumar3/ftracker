package com.ftracker.mobile.feature.counterparties.domain

import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import java.time.Instant
import java.time.LocalDate

data class CounterpartyMonthTotals(
    val debitMinor: Long,
    val creditMinor: Long
)

object CounterpartyMonthSummary {
    fun forCurrentIstMonth(
        transactions: List<TransactionEntity>,
        counterpartyId: String,
        nowEpochMs: Long
    ): CounterpartyMonthTotals {
        val nowDate: LocalDate = Instant.ofEpochMilli(nowEpochMs).atZone(SpendPeriod.IST).toLocalDate()
        val startMs: Long = nowDate.withDayOfMonth(1).atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()
        val endMs: Long = nowDate.withDayOfMonth(1).plusMonths(1).atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()
        var debitMinor: Long = 0L
        var creditMinor: Long = 0L
        for (row: TransactionEntity in transactions) {
            if (row.counterpartyId != counterpartyId) continue
            if (row.deletedAtEpochMs != null || !row.isReviewed || row.possibleDuplicateOfId != null) continue
            if (row.occurredAtEpochMs < startMs || row.occurredAtEpochMs >= endMs) continue
            when (row.type) {
                "DEBIT" -> debitMinor += row.amountMinor
                "CREDIT" -> creditMinor += row.amountMinor
            }
        }
        return CounterpartyMonthTotals(debitMinor, creditMinor)
    }
}
