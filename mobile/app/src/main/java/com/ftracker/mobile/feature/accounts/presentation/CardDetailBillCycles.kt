package com.ftracker.mobile.feature.accounts.presentation

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.domain.AccountStatementDay
import com.ftracker.mobile.feature.insights.domain.SpendPeriod

data class CardDetailBillOption(
    val key: String,
    val period: SpendPeriod,
    val statement: CardStatementEntity?,
    val isSinceLastBill: Boolean
)

object CardDetailBillCycles {
    fun options(
        account: AccountEntity,
        statements: List<CardStatementEntity>,
        nowEpochMs: Long
    ): List<CardDetailBillOption> {
        if (account.kind != "CREDIT_CARD") {
            return emptyList()
        }
        val today: java.time.LocalDate = SpendPeriod.istDate(nowEpochMs)
        val currentCycleDay: Int? = AccountStatementDay.resolve(account, statements)
        val currentPeriod: SpendPeriod = currentCycleDay?.let { day: Int ->
            SpendPeriod.currentCycle(day, nowEpochMs)
        } ?: SpendPeriod.currentMonth(nowEpochMs)
        val liveStatements: List<CardStatementEntity> = statements
            .filter { row: CardStatementEntity ->
                row.accountId == account.id && row.deletedAtEpochMs == null
            }
            .sortedByDescending { row: CardStatementEntity ->
                row.statementDateEpochMs ?: row.createdAtEpochMs
            }
        val statementOptions: List<CardDetailBillOption> = liveStatements.map { statement: CardStatementEntity ->
            val closeDate: java.time.LocalDate = SpendPeriod.istDate(
                statement.statementDateEpochMs ?: statement.createdAtEpochMs
            )
            val period: SpendPeriod = currentCycleDay?.let { day: Int ->
                SpendPeriod.CardCycle.containing(day, closeDate)
            } ?: SpendPeriod.CalendarMonth(closeDate.year, closeDate.monthValue)
            CardDetailBillOption(
                key = "statement:${statement.id}",
                period = period,
                statement = statement,
                isSinceLastBill = false
            )
        }.distinctBy { option: CardDetailBillOption -> option.period.startDate }
        val sinceStart: java.time.LocalDate = statementOptions.firstOrNull()?.period
            ?.endDateExclusive ?: currentPeriod.startDate
        val sinceEnd: java.time.LocalDate = today.plusDays(1)
        val sinceOption: CardDetailBillOption? = if (sinceStart < sinceEnd) {
            CardDetailBillOption(
                key = SINCE_LAST_BILL_KEY,
                period = SpendPeriod.CustomRange(sinceStart, sinceEnd),
                statement = null,
                isSinceLastBill = true
            )
        } else {
            null
        }
        if (statementOptions.isEmpty()) {
            return listOf(
                CardDetailBillOption(
                    key = CURRENT_CYCLE_KEY,
                    period = currentPeriod,
                    statement = null,
                    isSinceLastBill = false
                )
            )
        }
        return listOfNotNull(sinceOption) + statementOptions
    }

    fun defaultKey(
        options: List<CardDetailBillOption>,
        statements: List<CardStatementEntity>
    ): String? {
        val open: CardStatementEntity? = statements
            .filter { row: CardStatementEntity ->
                row.deletedAtEpochMs == null && row.status in OPEN_STATUSES
            }
            .minByOrNull { row: CardStatementEntity -> row.dueDateEpochMs }
        return open?.let { row: CardStatementEntity -> "statement:${row.id}" }
            ?.takeIf { key: String -> options.any { option: CardDetailBillOption -> option.key == key } }
            ?: options.firstOrNull { option: CardDetailBillOption -> !option.isSinceLastBill }?.key
    }

    const val SINCE_LAST_BILL_KEY: String = "since-last-bill"
    const val CURRENT_CYCLE_KEY: String = "current-cycle"
    private val OPEN_STATUSES: Set<String> = setOf("OPEN", "PARTIAL", "OVERDUE")
}
