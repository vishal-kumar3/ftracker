package com.ftracker.mobile.feature.transactions.domain

import java.time.Instant
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

object PossibleDuplicateMatcher {
    const val WINDOW_MS: Long = 120_000L
    // Explicit references tolerate late SMS: same IST day ±3 days.
    const val REFERENCE_WINDOW_MS: Long = 3L * 24L * 60L * 60L * 1000L
    private const val MIN_SUBSTRING_LENGTH: Int = 3

    data class Candidate(
        val id: String,
        val accountId: String?,
        val merchantName: String?,
        val occurredAtEpochMs: Long,
        val isTimeUnknown: Boolean
    )

    fun findMatchId(
        accountId: String?,
        merchantName: String?,
        occurredAtEpochMs: Long,
        isTimeUnknown: Boolean,
        candidates: List<Candidate>
    ): String? {
        if (accountId == null) {
            return null
        }
        return candidates
            .filter { candidate ->
                candidate.accountId == accountId &&
                    isCloseInTime(occurredAtEpochMs, isTimeUnknown, candidate) &&
                    isSimilarMerchant(merchantName, candidate.merchantName)
            }
            .minByOrNull { candidate -> abs(occurredAtEpochMs - candidate.occurredAtEpochMs) }
            ?.id
    }

    private fun isCloseInTime(
        occurredAtEpochMs: Long,
        isTimeUnknown: Boolean,
        candidate: Candidate
    ): Boolean {
        if (isTimeUnknown || candidate.isTimeUnknown) {
            return istDate(occurredAtEpochMs) == istDate(candidate.occurredAtEpochMs)
        }
        return abs(occurredAtEpochMs - candidate.occurredAtEpochMs) <= WINDOW_MS
    }

    // ponytail: substring matching handles issuer prefixes; add aliases if bank spellings diverge.
    private fun isSimilarMerchant(left: String?, right: String?): Boolean {
        val a: String = normalizeMerchant(left)
        val b: String = normalizeMerchant(right)
        if (a.isEmpty() || b.isEmpty()) {
            return true
        }
        if (a.length < MIN_SUBSTRING_LENGTH || b.length < MIN_SUBSTRING_LENGTH) {
            return a == b
        }
        return a.contains(b) || b.contains(a)
    }

    private fun normalizeMerchant(value: String?): String {
        return value.orEmpty().uppercase(Locale.ROOT).filter { char -> char.isLetterOrDigit() }
    }

    private fun istDate(epochMs: Long): LocalDate {
        return Instant.ofEpochMilli(epochMs)
            .atZone(StatementLineMatcher.IST)
            .toLocalDate()
    }
}
