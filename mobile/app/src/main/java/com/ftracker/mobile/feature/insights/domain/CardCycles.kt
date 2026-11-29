package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.domain.AccountStatementDay
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class CardCycleRow(
    val account: AccountEntity,
    val cycle: SpendPeriod.CardCycle,
    /** Net spend over the whole cycle (same window as the hero). */
    val spendMinor: Long,
    /** Days left including today. */
    val daysLeft: Int,
    /** Latest live statement, shown only because it exists; never invented. */
    val lastStatement: CardStatementEntity?
)

/** Combined Home strip: the current cycle of each credit card with a known statement day. */
object CardCycles {
    fun rows(
        accounts: List<AccountEntity>,
        statements: List<CardStatementEntity>,
        transactions: List<TransactionEntity>,
        nowEpochMs: Long
    ): List<CardCycleRow> {
        val today: LocalDate = SpendPeriod.istDate(nowEpochMs)
        return liveCards(accounts).mapNotNull { account: AccountEntity ->
            val day: Int = AccountStatementDay.resolve(account, statements) ?: return@mapNotNull null
            val cycle: SpendPeriod.CardCycle = SpendPeriod.CardCycle.containing(day, today)
            CardCycleRow(
                account = account,
                cycle = cycle,
                spendMinor = SpendBreakdown.compute(
                    transactions, accounts, SpendScope.Account(account.id), cycle.startEpochMs, cycle.endEpochMs
                ).netMinor,
                daysLeft = ChronoUnit.DAYS.between(today, cycle.endDateExclusive).toInt(),
                lastStatement = statements
                    .filter { row: CardStatementEntity -> row.accountId == account.id && row.deletedAtEpochMs == null }
                    .maxByOrNull { row: CardStatementEntity -> row.dueDateEpochMs }
            )
        }
    }

    /** Credit cards with no known day: a quiet "Set statement day" nudge, never cycle facts. */
    fun withoutStatementDay(
        accounts: List<AccountEntity>,
        statements: List<CardStatementEntity>
    ): List<AccountEntity> = liveCards(accounts).filter { account: AccountEntity ->
        AccountStatementDay.resolve(account, statements) == null
    }

    private fun liveCards(accounts: List<AccountEntity>): List<AccountEntity> = accounts.filter { account: AccountEntity ->
        account.kind == "CREDIT_CARD" && account.deletedAtEpochMs == null && !account.isArchived && account.isApproved
    }
}
