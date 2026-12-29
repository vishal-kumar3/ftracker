package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DueTimelineUrgencyTest {
    @Test
    fun mostUrgentAccountPrefersOverdueThenEarliestOpenDueDate(): Unit {
        val nowEpochMs: Long = 1_000L
        val statements: List<CardStatementEntity> = listOf(
            statement(id = "later-overdue", accountId = "acc-later", dueDateEpochMs = 900L),
            statement(id = "soon", accountId = "acc-soon", dueDateEpochMs = 1_100L),
            statement(id = "earlier-overdue", accountId = "acc-earlier", dueDateEpochMs = 800L),
            statement(id = "paid", accountId = "acc-paid", dueDateEpochMs = 700L, paidMinor = 100L, status = "PAID"),
            statement(id = "deleted", accountId = "acc-deleted", dueDateEpochMs = 600L, deletedAtEpochMs = 2L)
        )
        assertEquals("acc-earlier", DueTimeline.mostUrgentAccountId(statements, nowEpochMs))
    }

    @Test
    fun mostUrgentAccountIsNullWhenNoOutstandingStatement(): Unit {
        assertNull(
            DueTimeline.mostUrgentAccountId(
                listOf(statement(id = "paid", accountId = "acc-paid", dueDateEpochMs = 1L, paidMinor = 100L)),
                nowEpochMs = 2L
            )
        )
    }

    private fun statement(
        id: String,
        accountId: String,
        dueDateEpochMs: Long,
        paidMinor: Long = 0L,
        status: String = "OPEN",
        deletedAtEpochMs: Long? = null
    ): CardStatementEntity = CardStatementEntity(
        id = id,
        accountId = accountId,
        sourceAlertId = null,
        totalDueMinor = 100L,
        minimumDueMinor = null,
        dueDateEpochMs = dueDateEpochMs,
        statementDateEpochMs = null,
        paidMinor = paidMinor,
        status = status,
        createdAtEpochMs = 1L,
        updatedAtEpochMs = 1L,
        deletedAtEpochMs = deletedAtEpochMs
    )
}
