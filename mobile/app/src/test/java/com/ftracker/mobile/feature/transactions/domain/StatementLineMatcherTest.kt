package com.ftracker.mobile.feature.transactions.domain

import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class StatementLineMatcherTest {
    private val accountId: String = "acct-1"
    private val istNoonEpochMs: Long = LocalDate.of(2026, 3, 15)
        .atTime(12, 0)
        .atZone(StatementLineMatcher.IST)
        .toInstant()
        .toEpochMilli()

    @Test
    fun matchUniqueReference(): Unit {
        val candidates: List<StatementLineMatcher.Candidate> = listOf(
            candidate(id = "n1", reference = "609125741166", amountMinor = 100L),
            candidate(id = "n2", reference = "other", amountMinor = 100L)
        )
        val outcome: StatementLineMatcher.Outcome = StatementLineMatcher.match(
            type = "DEBIT",
            amountMinor = 100L,
            reference = "609125741166",
            accountId = accountId,
            occurredAtEpochMs = istNoonEpochMs,
            candidates = candidates
        )
        val matched: StatementLineMatcher.Outcome.Matched =
            assertIs<StatementLineMatcher.Outcome.Matched>(outcome)
        assertEquals("n1", matched.transactionId)
    }

    @Test
    fun matchFallsThroughToUniqueIstDayWhenReferenceMissing(): Unit {
        val postTimeMs: Long = LocalDate.of(2026, 3, 15)
            .atTime(18, 30)
            .atZone(StatementLineMatcher.IST)
            .toInstant()
            .toEpochMilli()
        val candidates: List<StatementLineMatcher.Candidate> = listOf(
            candidate(
                id = "n1",
                reference = null,
                amountMinor = 45000L,
                occurredAtEpochMs = postTimeMs
            )
        )
        val outcome: StatementLineMatcher.Outcome = StatementLineMatcher.match(
            type = "DEBIT",
            amountMinor = 45000L,
            reference = null,
            accountId = accountId,
            occurredAtEpochMs = istNoonEpochMs,
            candidates = candidates
        )
        val matched: StatementLineMatcher.Outcome.Matched =
            assertIs<StatementLineMatcher.Outcome.Matched>(outcome)
        assertEquals("n1", matched.transactionId)
    }

    @Test
    fun matchMissWhenTwoSameAmountSameDay(): Unit {
        val candidates: List<StatementLineMatcher.Candidate> = listOf(
            candidate(id = "n1", reference = null, amountMinor = 500L),
            candidate(id = "n2", reference = null, amountMinor = 500L)
        )
        val outcome: StatementLineMatcher.Outcome = StatementLineMatcher.match(
            type = "DEBIT",
            amountMinor = 500L,
            reference = null,
            accountId = accountId,
            occurredAtEpochMs = istNoonEpochMs,
            candidates = candidates
        )
        assertEquals(StatementLineMatcher.Outcome.Miss, outcome)
    }

    @Test
    fun matchIgnoresStatementImportCandidates(): Unit {
        val candidates: List<StatementLineMatcher.Candidate> = listOf(
            candidate(
                id = "import-1",
                reference = "609125741166",
                amountMinor = 100L,
                isStatementImport = true
            )
        )
        val outcome: StatementLineMatcher.Outcome = StatementLineMatcher.match(
            type = "DEBIT",
            amountMinor = 100L,
            reference = "609125741166",
            accountId = accountId,
            occurredAtEpochMs = istNoonEpochMs,
            candidates = candidates
        )
        assertEquals(StatementLineMatcher.Outcome.Miss, outcome)
    }

    @Test
    fun matchRefMissThenUniqueDayMatch(): Unit {
        val candidates: List<StatementLineMatcher.Candidate> = listOf(
            candidate(id = "n1", reference = "different-ref", amountMinor = 200L)
        )
        val outcome: StatementLineMatcher.Outcome = StatementLineMatcher.match(
            type = "DEBIT",
            amountMinor = 200L,
            reference = "missing-ref",
            accountId = accountId,
            occurredAtEpochMs = istNoonEpochMs,
            candidates = candidates
        )
        val matched: StatementLineMatcher.Outcome.Matched =
            assertIs<StatementLineMatcher.Outcome.Matched>(outcome)
        assertEquals("n1", matched.transactionId)
    }

    @Test
    fun istDayBoundsSpansIstMidnight(): Unit {
        val (startMs: Long, endMs: Long) = StatementLineMatcher.istDayBounds(istNoonEpochMs)
        val startDay: LocalDate =
            LocalDate.ofInstant(java.time.Instant.ofEpochMilli(startMs), StatementLineMatcher.IST)
        val endDay: LocalDate =
            LocalDate.ofInstant(java.time.Instant.ofEpochMilli(endMs), StatementLineMatcher.IST)
        assertEquals(LocalDate.of(2026, 3, 15), startDay)
        assertEquals(LocalDate.of(2026, 3, 15), endDay)
        assertTrue(startMs < istNoonEpochMs)
        assertTrue(endMs > istNoonEpochMs)
        assertEquals(ZoneOffset.ofHoursMinutes(5, 30), StatementLineMatcher.IST.rules.getOffset(
            java.time.Instant.ofEpochMilli(startMs)
        ))
    }

    private fun candidate(
        id: String,
        reference: String?,
        amountMinor: Long,
        occurredAtEpochMs: Long = istNoonEpochMs,
        isStatementImport: Boolean = false
    ): StatementLineMatcher.Candidate {
        return StatementLineMatcher.Candidate(
            id = id,
            reference = reference,
            type = "DEBIT",
            amountMinor = amountMinor,
            accountId = accountId,
            occurredAtEpochMs = occurredAtEpochMs,
            isStatementImport = isStatementImport
        )
    }
}
