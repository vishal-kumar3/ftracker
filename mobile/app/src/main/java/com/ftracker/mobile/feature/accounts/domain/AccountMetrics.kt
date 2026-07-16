package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import kotlin.math.roundToInt

data class AccountGlanceMetrics(
    val outstandingMinor: Long?,
    val availableMinor: Long?,
    val nextDueEpochMs: Long?,
    val nextDueStatus: String?,
    val utilizationPct: Int?,
    val openStatementId: String?
)

object AccountMetrics {
    fun forAccount(
        account: AccountEntity,
        statements: List<CardStatementEntity>,
        transactions: List<TransactionEntity> = emptyList()
    ): AccountGlanceMetrics {
        if (!account.isApproved) {
            return AccountGlanceMetrics(
                outstandingMinor = null,
                availableMinor = null,
                nextDueEpochMs = null,
                nextDueStatus = null,
                utilizationPct = null,
                openStatementId = null
            )
        }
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
            openStatementId = open?.id
        )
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
}

data class AccountListItem(
    val account: AccountEntity,
    val metrics: AccountGlanceMetrics
)
