package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.feature.accounts.data.local.UtilizationTarget
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.insights.domain.SpendFilter
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

data class AccountGlanceMetrics(
    val outstandingMinor: Long?,
    val availableMinor: Long?,
    val nextDueEpochMs: Long?,
    val nextDueStatus: String?,
    val utilizationPct: Int?,
    val openStatementId: String?,
    /** The card's target when it applies (credit card with a limit, target on); null otherwise. */
    val utilizationTargetPercent: Int? = null,
    val isAboveUtilizationTarget: Boolean = false
)

object AccountMetrics {
    fun forAccount(
        account: AccountEntity,
        statements: List<CardStatementEntity>,
        transactions: List<TransactionEntity> = emptyList()
    ): AccountGlanceMetrics {
        val open: CardStatementEntity? = statements
            .filter { statement ->
                statement.deletedAtEpochMs == null &&
                    statement.accountId == account.id &&
                    statement.status in OPEN_STATUSES
            }
            .minByOrNull { statement -> statement.dueDateEpochMs }
        val outstandingMinor: Long? =
            if (open == null) {
                null
            } else {
                (open.totalDueMinor - open.paidMinor).coerceAtLeast(0L)
            }
        val credit: UsedCredit? =
            if (
                account.kind == "CREDIT_CARD" &&
                account.creditLimitMinor != null &&
                account.creditLimitMinor > 0L
            ) {
                usedCreditMinor(
                    creditLimitMinor = account.creditLimitMinor,
                    billedOutstandingMinor = outstandingMinor ?: 0L,
                    transactions = transactions,
                    accountId = account.id
                )
            } else {
                null
            }
        return AccountGlanceMetrics(
            outstandingMinor = outstandingMinor,
            availableMinor = credit?.availableMinor,
            nextDueEpochMs = open?.dueDateEpochMs,
            nextDueStatus = open?.status,
            utilizationPct = credit?.utilizationPct,
            openStatementId = open?.id,
            utilizationTargetPercent = account.utilizationTargetPercent.takeIf { target -> credit != null && target > 0 },
            isAboveUtilizationTarget = credit != null && UtilizationTarget.isAbove(
                credit.usedMinor, account.creditLimitMinor ?: 0L, account.utilizationTargetPercent
            )
        )
    }

    fun estimateRewardsMtd(
        account: AccountEntity,
        transactions: List<TransactionEntity>,
        nowEpochMs: Long,
        zoneId: ZoneId = SpendPeriod.IST
    ): Long {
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
        return estimateRewardsMinor(account, transactions, startMs, endMs)
    }

    fun estimateRewardsMinor(
        account: AccountEntity,
        transactions: List<TransactionEntity>,
        startMs: Long,
        endMs: Long
    ): Long {
        val baseBps: Int = account.rewardBaseBps ?: return 0L
        val overrides: Map<String, Int> = parseCategoryBps(account.rewardCategoryJson)
        var total: Long = 0L
        for (row in transactions) {
            if (
                row.accountId != account.id ||
                SpendFilter.kindOf(row) != SpendFilter.Kind.GROSS ||
                row.occurredAtEpochMs < startMs ||
                row.occurredAtEpochMs >= endMs
            ) {
                continue
            }
            val categoryId: String? = row.categoryId
            val bps: Int = if (categoryId != null) {
                overrides[categoryId] ?: baseBps
            } else {
                baseBps
            }
            total += (row.amountMinor * bps.toLong()) / 10_000L
        }
        return total
    }

    // ponytail: flat {"categoryId":bps} only; nested JSON needs a real parser
    internal fun parseCategoryBps(json: String?): Map<String, Int> {
        if (json.isNullOrBlank()) {
            return emptyMap()
        }
        val overrides: MutableMap<String, Int> = mutableMapOf()
        val matches = CATEGORY_BPS_ENTRY.findAll(json)
        for (match in matches) {
            overrides[match.groupValues[1]] = match.groupValues[2].toInt()
        }
        return overrides
    }

    internal fun netCardActivityMinor(
        accountId: String,
        transactions: List<TransactionEntity>,
        afterEpochMs: Long? = null
    ): Long {
        var net: Long = 0L
        for (row in transactions) {
            if (row.deletedAtEpochMs != null || row.accountId != accountId) {
                continue
            }
            if (afterEpochMs != null && row.occurredAtEpochMs <= afterEpochMs) {
                continue
            }
            when (row.type) {
                "DEBIT" -> net += row.amountMinor
                "CREDIT" -> net -= row.amountMinor
            }
        }
        return net
    }

    internal fun latestAvailableBalanceMinor(
        accountId: String,
        transactions: List<TransactionEntity>
    ): Long? {
        var latestEpochMs: Long = -1L
        var availableMinor: Long? = null
        for (row in transactions) {
            if (
                row.deletedAtEpochMs != null ||
                row.accountId != accountId ||
                row.availableBalanceMinor == null ||
                row.occurredAtEpochMs < latestEpochMs
            ) {
                continue
            }
            latestEpochMs = row.occurredAtEpochMs
            availableMinor = row.availableBalanceMinor
        }
        return availableMinor
    }

    internal fun usedCreditMinor(
        creditLimitMinor: Long,
        billedOutstandingMinor: Long,
        transactions: List<TransactionEntity>,
        accountId: String
    ): UsedCredit {
        val reportedAvailable: Long? = latestAvailableBalanceMinor(accountId, transactions)
        if (reportedAvailable != null) {
            val usedMinor: Long = (creditLimitMinor - reportedAvailable).coerceAtLeast(0L)
            return UsedCredit(
                usedMinor = usedMinor,
                availableMinor = reportedAvailable.coerceAtLeast(0L),
                utilizationPct = utilizationPct(usedMinor, creditLimitMinor)
            )
        }
        val txnNet: Long = netCardActivityMinor(accountId, transactions, null).coerceAtLeast(0L)
        val usedMinor: Long = maxOf(billedOutstandingMinor, txnNet)
        return UsedCredit(
            usedMinor = usedMinor,
            availableMinor = (creditLimitMinor - usedMinor).coerceAtLeast(0L),
            utilizationPct = utilizationPct(usedMinor, creditLimitMinor)
        )
    }

    private fun utilizationPct(usedMinor: Long, creditLimitMinor: Long): Int {
        return ((usedMinor * 100.0) / creditLimitMinor.toDouble()).roundToInt()
    }

    internal data class UsedCredit(
        val usedMinor: Long,
        val availableMinor: Long,
        val utilizationPct: Int
    )

    private val OPEN_STATUSES: Set<String> = setOf("OPEN", "PARTIAL", "OVERDUE")
    private val CATEGORY_BPS_ENTRY: Regex = Regex("\"([^\"]+)\"\\s*:\\s*(-?\\d+)")
}

data class AccountListItem(
    val account: AccountEntity,
    val metrics: AccountGlanceMetrics
)
