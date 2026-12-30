package com.ftracker.mobile.feature.home.domain

import com.ftracker.mobile.core.transactions.MoneyInSignals
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.insights.domain.BridgeLine
import com.ftracker.mobile.feature.insights.domain.CardCycles
import com.ftracker.mobile.feature.insights.domain.MoneyKindTags
import com.ftracker.mobile.feature.insights.domain.SpendBreakdown
import com.ftracker.mobile.feature.insights.domain.SpendBridge
import com.ftracker.mobile.feature.insights.domain.SpendFilter
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.insights.domain.SpendScope
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** A figure behind one Home row: the total, how many rows make it, and the largest row's name and date. */
data class HomeLine(
    val amountMinor: Long,
    val count: Int,
    val name: String? = null,
    val dateEpochMs: Long? = null
)

data class HomeAccountDigest(
    val moneyIn: HomeLine? = null,
    val billsPaid: HomeLine? = null,
    val pending: HomeLine? = null,
    /** Net spend since the last statement closed; null when no statement date is known. */
    val sinceBillMinor: Long? = null,
    val sinceBillEpochMs: Long? = null,
    /** The latest statement, only when it was settled today. */
    val paidToday: CardStatementEntity? = null
)

data class HomeUnbilledCard(val account: AccountEntity, val closesEpochMs: Long, val spendMinor: Long)

/** The same merchant filed under the same category [count] times running. */
data class RepeatStreak(val categoryId: String, val count: Int) {
    companion object {
        private const val MIN_COUNT: Int = 3

        fun longest(rows: List<TransactionEntity>): RepeatStreak? = rows
            .filter { row ->
                row.isReviewed && row.deletedAtEpochMs == null && row.type == TransactionType.DEBIT.name
            }
            .groupBy { row -> SpendBreakdown.merchantKey(row.merchantName) }
            .filterKeys { key -> key != SpendBreakdown.UNKNOWN_MERCHANT }
            .values
            .mapNotNull { group ->
                val newestFirst: List<TransactionEntity> = group.sortedByDescending { row -> row.occurredAtEpochMs }
                val categoryId: String = newestFirst.first().categoryId ?: return@mapNotNull null
                RepeatStreak(categoryId, newestFirst.takeWhile { row -> row.categoryId == categoryId }.size)
            }
            .filter { streak -> streak.count >= MIN_COUNT }
            .maxByOrNull { streak -> streak.count }
    }
}

data class HomeDigest(
    val runningSpendMinor: List<Long> = emptyList(),
    val periodDays: Int = 0,
    val pending: HomeLine? = null,
    val oneOff: HomeLine? = null,
    val everydayMinor: Long = 0L,
    val accounts: Map<String, HomeAccountDigest> = emptyMap(),
    val paidStatements: List<CardStatementEntity> = emptyList(),
    val unbilledCards: List<HomeUnbilledCard> = emptyList()
) {
    companion object {
        private const val PAID_HISTORY_DAYS: Long = 45L

        /**
         * Cumulative net spend at the end of each elapsed day of [period], by the same rows as the hero total
         * (SpendBreakdown). Rows dated after today are folded into today so the last value equals the hero.
         */
        fun runningSpend(
            rows: List<TransactionEntity>,
            accounts: List<AccountEntity>,
            scope: SpendScope,
            period: SpendPeriod,
            today: LocalDate,
            hideInvestments: Boolean = false
        ): List<Long> {
            val elapsed: Int = (ChronoUnit.DAYS.between(period.startDate, today).toInt() + 1)
                .coerceIn(0, period.dayCount)
            if (elapsed == 0) {
                return emptyList()
            }
            val perDay: LongArray = LongArray(elapsed)
            for (row: TransactionEntity in rows) {
                if (row.occurredAtEpochMs < period.startEpochMs || row.occurredAtEpochMs >= period.endEpochMs ||
                    !scope.includes(row, accounts)
                ) {
                    continue
                }
                val day: Int = ChronoUnit.DAYS.between(period.startDate, SpendPeriod.istDate(row.occurredAtEpochMs))
                    .toInt()
                perDay[day.coerceIn(0, elapsed - 1)] += SpendFilter.contributionMinor(row, hideInvestments)
            }
            var total: Long = 0L
            return perDay.map { amount: Long ->
                total += amount
                total.coerceAtLeast(0L)
            }
        }

        /** Discarding in Inbox only dismisses the alert, so its unreviewed row stays in the table. */
        fun withoutDiscarded(rows: List<TransactionEntity>, inboxIds: Set<String>): List<TransactionEntity> =
            rows.filter { row -> row.isReviewed || row.id in inboxIds }

        fun compute(
            rows: List<TransactionEntity>,
            accounts: List<AccountEntity>,
            statements: List<CardStatementEntity>,
            scope: SpendScope,
            period: SpendPeriod,
            bridge: SpendBridge,
            nowEpochMs: Long,
            hideInvestments: Boolean = false
        ): HomeDigest {
            val today: LocalDate = SpendPeriod.istDate(nowEpochMs)
            val unreviewed: List<TransactionEntity> = rows.filter { row ->
                !row.isReviewed && row.deletedAtEpochMs == null && row.amountMinor > 0L
            }
            val live: List<CardStatementEntity> = statements.filter { statement -> statement.deletedAtEpochMs == null }
            val perAccount: Map<String, HomeAccountDigest> = accounts
                .filter { account -> account.isApproved && !account.isArchived && account.deletedAtEpochMs == null }
                .associate { account ->
                    account.id to forAccount(account, rows, unreviewed, accounts, live, period, today, hideInvestments)
                }
            val openAccountIds: Set<String> = live
                .filter { statement -> statement.status != "PAID" && statement.paidMinor < statement.totalDueMinor }
                .map { statement -> statement.accountId }
                .toSet()
            val paidSince: LocalDate = today.minusDays(PAID_HISTORY_DAYS)
            return HomeDigest(
                runningSpendMinor = runningSpend(rows, accounts, scope, period, today, hideInvestments),
                periodDays = period.dayCount,
                pending = pendingLine(unreviewed),
                oneOff = line(bridge.rows[BridgeLine.ONE_OFF].orEmpty()),
                everydayMinor = bridge.everydayMinor,
                accounts = perAccount,
                paidStatements = live
                    .filter { statement ->
                        statement.status == "PAID" &&
                            SpendPeriod.istDate(statement.dueDateEpochMs) >= paidSince
                    }
                    .sortedByDescending { statement -> statement.dueDateEpochMs }
                    .distinctBy { statement -> statement.accountId },
                unbilledCards = CardCycles.rows(accounts, statements, rows, nowEpochMs)
                    .filter { row -> row.account.id !in openAccountIds }
                    .map { row ->
                        HomeUnbilledCard(
                            row.account,
                            row.cycle.endDateExclusive.minusDays(1).atStartOfDay(SpendPeriod.IST).toInstant()
                                .toEpochMilli(),
                            row.spendMinor
                        )
                    }
            )
        }

        private fun forAccount(
            account: AccountEntity,
            rows: List<TransactionEntity>,
            unreviewed: List<TransactionEntity>,
            accounts: List<AccountEntity>,
            statements: List<CardStatementEntity>,
            period: SpendPeriod,
            today: LocalDate,
            hideInvestments: Boolean
        ): HomeAccountDigest {
            val scope: SpendScope = SpendScope.Account(account.id)
            val inPeriod: List<TransactionEntity> = rows.filter { row ->
                SpendFilter.isCountable(row) && row.occurredAtEpochMs >= period.startEpochMs &&
                    row.occurredAtEpochMs < period.endEpochMs && scope.includes(row, accounts)
            }
            val latest: CardStatementEntity? = statements
                .filter { statement -> statement.accountId == account.id }
                .maxByOrNull { statement -> statement.dueDateEpochMs }
            val closed: LocalDate? = latest?.statementDateEpochMs?.let { epoch -> SpendPeriod.istDate(epoch) }
            val since: LocalDate? = closed?.plusDays(1)?.takeIf { date -> date <= today }
            return HomeAccountDigest(
                moneyIn = line(
                    inPeriod.filter { row ->
                        val tags: List<String> = TransactionTags.decode(row.tagsJson)
                        row.type == "CREDIT" && !tags.contains(MoneyInSignals.TAG_REPAYMENT) &&
                            !tags.contains(MoneyKindTags.OWN_TRANSFER)
                    }
                ),
                billsPaid = line(
                    inPeriod.filter { row ->
                        row.type == "DEBIT" && MoneyKindTags.isBillPayment(TransactionTags.decode(row.tagsJson))
                    }
                ),
                pending = pendingLine(unreviewed.filter { row -> scope.includes(row, accounts) }),
                sinceBillMinor = since?.let { date ->
                    SpendBreakdown.compute(
                        rows, accounts, scope,
                        date.atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli(),
                        today.plusDays(1).atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli(),
                        hideInvestments
                    ).netMinor
                },
                sinceBillEpochMs = since?.atStartOfDay(SpendPeriod.IST)?.toInstant()?.toEpochMilli(),
                paidToday = latest?.takeIf { statement ->
                    statement.status == "PAID" && SpendPeriod.istDate(statement.updatedAtEpochMs) == today
                }
            )
        }

        /** Count is every unreviewed row; the amount is only the money going out. */
        private fun pendingLine(rows: List<TransactionEntity>): HomeLine? {
            if (rows.isEmpty()) {
                return null
            }
            return HomeLine(rows.filter { row -> row.type == "DEBIT" }.sumOf { row -> row.amountMinor }, rows.size)
        }

        private fun line(rows: List<TransactionEntity>): HomeLine? {
            val largest: TransactionEntity = rows.maxByOrNull { row -> row.amountMinor } ?: return null
            return HomeLine(
                amountMinor = rows.sumOf { row -> row.amountMinor },
                count = rows.size,
                name = largest.merchantName,
                dateEpochMs = largest.occurredAtEpochMs
            )
        }
    }
}
