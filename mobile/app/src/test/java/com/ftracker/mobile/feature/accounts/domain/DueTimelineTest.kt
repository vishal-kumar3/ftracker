package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import kotlin.test.Test
import kotlin.test.assertEquals

class DueTimelineTest {
    private val nowEpochMs: Long = 1_752_667_200_000L // 2026-07-16T12:00:00Z
    private val dayMs: Long = 86_400_000L

    @Test
    fun classifyMatchesPaidOverdueSoonAndLater(): Unit {
        assertEquals(DueGroupId.PAID, DueTimeline.classify("PAID", nowEpochMs - dayMs, nowEpochMs))
        assertEquals(DueGroupId.OVERDUE, DueTimeline.classify("OVERDUE", nowEpochMs + dayMs, nowEpochMs))
        assertEquals(DueGroupId.OVERDUE, DueTimeline.classify("OPEN", nowEpochMs - 1L, nowEpochMs))
        assertEquals(true, DueTimeline.isOverdue("OPEN", nowEpochMs - 1L, nowEpochMs))
        assertEquals(
            DueGroupId.DUE_SOON,
            DueTimeline.classify("OPEN", nowEpochMs + DueTimeline.DUE_SOON_WINDOW_MS, nowEpochMs)
        )
        assertEquals(
            DueGroupId.LATER,
            DueTimeline.classify("OPEN", nowEpochMs + DueTimeline.DUE_SOON_WINDOW_MS + 1L, nowEpochMs)
        )
    }

    @Test
    fun buildGroupsSortsAndSkipsDeleted(): Unit {
        val account: AccountEntity = sampleAccount()
        val groups: List<DueTimelineGroup> = DueTimeline.build(
            statements = listOf(
                sampleStatement(id = "later", dueDateEpochMs = nowEpochMs + DueTimeline.DUE_SOON_WINDOW_MS + 10_000L, status = "OPEN"),
                sampleStatement(id = "soon-b", dueDateEpochMs = nowEpochMs + 2L * dayMs, status = "OPEN"),
                sampleStatement(id = "soon-a", dueDateEpochMs = nowEpochMs + dayMs, status = "PARTIAL"),
                sampleStatement(id = "over", dueDateEpochMs = nowEpochMs - dayMs, status = "OPEN"),
                sampleStatement(id = "paid", dueDateEpochMs = nowEpochMs - 10L, status = "PAID", paidMinor = 10_000L),
                sampleStatement(id = "gone", dueDateEpochMs = nowEpochMs, status = "OPEN", deletedAtEpochMs = nowEpochMs)
            ),
            accounts = listOf(account),
            nowEpochMs = nowEpochMs
        )
        assertEquals(
            listOf(DueGroupId.OVERDUE, DueGroupId.DUE_SOON, DueGroupId.LATER, DueGroupId.PAID),
            groups.map { group -> group.id }
        )
        assertEquals(listOf("over"), groups[0].items.map { item -> item.statement.id })
        assertEquals(listOf("soon-a", "soon-b"), groups[1].items.map { item -> item.statement.id })
        assertEquals(listOf("later"), groups[2].items.map { item -> item.statement.id })
        assertEquals(0L, groups[3].items[0].outstandingMinor)
        assertEquals(3, DueTimeline.countNeedsAttention(groups))
        assertEquals("over", DueTimeline.nextOpenItem(groups)?.statement?.id)
    }

    @Test
    fun nextOpenItemReturnsNullWhenOnlyPaid(): Unit {
        val account: AccountEntity = sampleAccount()
        val groups: List<DueTimelineGroup> = DueTimeline.build(
            statements = listOf(
                sampleStatement(id = "paid", dueDateEpochMs = nowEpochMs - 10L, status = "PAID", paidMinor = 10_000L)
            ),
            accounts = listOf(account),
            nowEpochMs = nowEpochMs
        )
        assertEquals(null, DueTimeline.nextOpenItem(groups))
    }

    @Test
    fun buildIncludesStatementsForUnapprovedAccounts(): Unit {
        val unapproved: AccountEntity = sampleAccount().copy(isApproved = false)
        val groups: List<DueTimelineGroup> = DueTimeline.build(
            statements = listOf(
                sampleStatement(id = "over", dueDateEpochMs = nowEpochMs - dayMs, status = "OPEN"),
                sampleStatement(id = "paid", dueDateEpochMs = nowEpochMs - 10L, status = "PAID", paidMinor = 10_000L)
            ),
            accounts = listOf(unapproved),
            nowEpochMs = nowEpochMs
        )
        assertEquals(listOf(DueGroupId.OVERDUE, DueGroupId.PAID), groups.map { group -> group.id })
        assertEquals("over", groups[0].items[0].statement.id)
    }

    private fun sampleAccount(): AccountEntity {
        return AccountEntity(
            id = "acc-1",
            displayName = "HDFC Millennia",
            kind = "CREDIT_CARD",
            bankCode = "HDFC",
            lastDigits = "1234",
            currencyCode = "INR",
            creditLimitMinor = 100_000_00L,
            rewardBaseBps = null,
            rewardCategoryJson = null,
            colorHex = null,
            isArchived = false,
            isApproved = true,
            createdAtEpochMs = nowEpochMs,
            updatedAtEpochMs = nowEpochMs,
            deletedAtEpochMs = null
        )
    }

    private fun sampleStatement(
        id: String,
        dueDateEpochMs: Long,
        status: String,
        paidMinor: Long = 0L,
        deletedAtEpochMs: Long? = null
    ): CardStatementEntity {
        return CardStatementEntity(
            id = id,
            accountId = "acc-1",
            sourceAlertId = null,
            totalDueMinor = 10_000L,
            minimumDueMinor = 1_000L,
            dueDateEpochMs = dueDateEpochMs,
            statementDateEpochMs = null,
            paidMinor = paidMinor,
            status = status,
            createdAtEpochMs = nowEpochMs,
            updatedAtEpochMs = nowEpochMs,
            deletedAtEpochMs = deletedAtEpochMs
        )
    }
}
