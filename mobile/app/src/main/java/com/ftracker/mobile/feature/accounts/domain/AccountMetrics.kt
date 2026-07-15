package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity

data class AccountGlanceMetrics(
    val outstandingMinor: Long?,
    val nextDueEpochMs: Long?,
    val nextDueStatus: String?,
    val utilizationPct: Int?,
    val openStatementId: String?
)

object AccountMetrics {
    fun forAccount(
        account: AccountEntity,
        statements: List<CardStatementEntity>
    ): AccountGlanceMetrics {
        val open: CardStatementEntity? = statements
            .filter { statement ->
                statement.deletedAtEpochMs == null &&
                    statement.accountId == account.id &&
                    statement.status in OPEN_STATUSES
            }
            .minByOrNull { statement -> statement.dueDateEpochMs }
        if (open == null) {
            return AccountGlanceMetrics(
                outstandingMinor = null,
                nextDueEpochMs = null,
                nextDueStatus = null,
                utilizationPct = null,
                openStatementId = null
            )
        }
        val outstandingMinor: Long = (open.totalDueMinor - open.paidMinor).coerceAtLeast(0L)
        val utilizationPct: Int? =
            if (
                account.kind == "CREDIT_CARD" &&
                account.creditLimitMinor != null &&
                account.creditLimitMinor > 0L
            ) {
                ((outstandingMinor * 100L) / account.creditLimitMinor).toInt()
            } else {
                null
            }
        return AccountGlanceMetrics(
            outstandingMinor = outstandingMinor,
            nextDueEpochMs = open.dueDateEpochMs,
            nextDueStatus = open.status,
            utilizationPct = utilizationPct,
            openStatementId = open.id
        )
    }

    private val OPEN_STATUSES: Set<String> = setOf("OPEN", "PARTIAL", "OVERDUE")
}

data class AccountListItem(
    val account: AccountEntity,
    val metrics: AccountGlanceMetrics
)
