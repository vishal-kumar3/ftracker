package com.ftracker.mobile.feature.transactions.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

object StatementLineMatcher {
    val IST: ZoneId = ZoneId.of("Asia/Kolkata")
    const val STATEMENT_ONLY_TAG: String = "statement_only"

    data class Candidate(
        val id: String,
        val reference: String?,
        val type: String,
        val amountMinor: Long,
        val accountId: String?,
        val occurredAtEpochMs: Long,
        val isStatementImport: Boolean
    )

    sealed interface Outcome {
        data class Matched(val transactionId: String) : Outcome
        data object Miss : Outcome
    }

    fun istDayBounds(occurredAtEpochMs: Long): Pair<Long, Long> {
        val day: LocalDate = LocalDate.ofInstant(Instant.ofEpochMilli(occurredAtEpochMs), IST)
        val startMs: Long = day.atStartOfDay(IST).toInstant().toEpochMilli()
        val endMs: Long = day.plusDays(1).atStartOfDay(IST).toInstant().toEpochMilli() - 1L
        return startMs to endMs
    }

    fun match(
        type: String,
        amountMinor: Long,
        reference: String?,
        accountId: String,
        occurredAtEpochMs: Long,
        candidates: List<Candidate>
    ): Outcome {
        val live: List<Candidate> = candidates.filter { candidate -> !candidate.isStatementImport }
        if (!reference.isNullOrBlank()) {
            val byRef: List<Candidate> = live.filter { candidate ->
                candidate.reference == reference &&
                    candidate.type == type &&
                    candidate.amountMinor == amountMinor
            }
            if (byRef.size == 1) {
                return Outcome.Matched(byRef[0].id)
            }
            if (byRef.size > 1) {
                // ponytail: ambiguous UPI refs — insert statement_only; upgrade: manual link UI
                return Outcome.Miss
            }
        }
        val day: LocalDate = LocalDate.ofInstant(Instant.ofEpochMilli(occurredAtEpochMs), IST)
        val byDay: List<Candidate> = live.filter { candidate ->
            candidate.type == type &&
                candidate.amountMinor == amountMinor &&
                candidate.accountId == accountId &&
                LocalDate.ofInstant(Instant.ofEpochMilli(candidate.occurredAtEpochMs), IST) == day
        }
        return when (byDay.size) {
            1 -> Outcome.Matched(byDay[0].id)
            else -> Outcome.Miss
        }
    }
}
