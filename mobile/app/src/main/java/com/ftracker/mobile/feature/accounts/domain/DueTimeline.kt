package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity

enum class DueGroupId {
    OVERDUE,
    DUE_SOON,
    LATER,
    PAID
}

data class DueTimelineItem(
    val statement: CardStatementEntity,
    val account: AccountEntity?,
    val group: DueGroupId,
    val outstandingMinor: Long
)

data class DueTimelineGroup(
    val id: DueGroupId,
    val items: List<DueTimelineItem>
)

object DueTimeline {
    /** Matches reminder offsets: due within 7 days is "due soon". */
    const val DUE_SOON_WINDOW_MS: Long = 7L * 24L * 60L * 60L * 1000L

    fun classify(
        status: String,
        dueDateEpochMs: Long,
        nowEpochMs: Long
    ): DueGroupId {
        if (status == "PAID") {
            return DueGroupId.PAID
        }
        if (status == "OVERDUE" || dueDateEpochMs < nowEpochMs) {
            return DueGroupId.OVERDUE
        }
        if (dueDateEpochMs <= nowEpochMs + DUE_SOON_WINDOW_MS) {
            return DueGroupId.DUE_SOON
        }
        return DueGroupId.LATER
    }

    fun isOverdue(status: String, dueDateEpochMs: Long, nowEpochMs: Long): Boolean {
        return classify(status, dueDateEpochMs, nowEpochMs) == DueGroupId.OVERDUE
    }

    fun build(
        statements: List<CardStatementEntity>,
        accounts: List<AccountEntity>,
        nowEpochMs: Long
    ): List<DueTimelineGroup> {
        val accountById: Map<String, AccountEntity> = accounts.associateBy { account -> account.id }
        val buckets: MutableMap<DueGroupId, MutableList<DueTimelineItem>> =
            mutableMapOf(
                DueGroupId.OVERDUE to mutableListOf(),
                DueGroupId.DUE_SOON to mutableListOf(),
                DueGroupId.LATER to mutableListOf(),
                DueGroupId.PAID to mutableListOf()
            )
        for (statement in statements) {
            if (statement.deletedAtEpochMs != null) {
                continue
            }
            val account: AccountEntity? = accountById[statement.accountId]
            if (account == null) {
                continue
            }
            val group: DueGroupId = classify(
                status = statement.status,
                dueDateEpochMs = statement.dueDateEpochMs,
                nowEpochMs = nowEpochMs
            )
            buckets.getValue(group).add(
                DueTimelineItem(
                    statement = statement,
                    account = account,
                    group = group,
                    outstandingMinor = (statement.totalDueMinor - statement.paidMinor).coerceAtLeast(0L)
                )
            )
        }
        for (groupId in DueGroupId.entries) {
            buckets.getValue(groupId).sortBy { item -> item.statement.dueDateEpochMs }
        }
        return DueGroupId.entries.mapNotNull { groupId ->
            val items: List<DueTimelineItem> = buckets.getValue(groupId)
            if (items.isEmpty()) {
                null
            } else {
                DueTimelineGroup(id = groupId, items = items)
            }
        }
    }

    fun countNeedsAttention(groups: List<DueTimelineGroup>): Int {
        return groups.sumOf { group ->
            if (group.id == DueGroupId.OVERDUE || group.id == DueGroupId.DUE_SOON) {
                group.items.size
            } else {
                0
            }
        }
    }

    fun nextOpenItem(groups: List<DueTimelineGroup>): DueTimelineItem? {
        return groups.firstOrNull { group -> group.id != DueGroupId.PAID }?.items?.firstOrNull()
    }

    fun mostUrgentAccountId(statements: List<CardStatementEntity>, nowEpochMs: Long): String? {
        return statements.asSequence()
            .filter { statement ->
                statement.deletedAtEpochMs == null &&
                    statement.status != "PAID" &&
                    statement.paidMinor < statement.totalDueMinor
            }
            .minWithOrNull(
                compareBy<CardStatementEntity> { statement ->
                    classify(statement.status, statement.dueDateEpochMs, nowEpochMs).ordinal
                }.thenBy { statement -> statement.dueDateEpochMs }
                    .thenBy { statement -> statement.accountId }
                    .thenBy { statement -> statement.id }
            )
            ?.accountId
    }
}
