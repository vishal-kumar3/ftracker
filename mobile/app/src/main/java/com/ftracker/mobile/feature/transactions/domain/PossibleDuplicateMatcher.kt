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
    // Gateway descriptor before '*', e.g. "RSP*SHOP" on a card SMS vs "SHOP" on the email.
    private val GATEWAY_PREFIX: Regex = Regex("^[A-Z0-9]{2,8}\\s*\\*\\s*")
    // ponytail: fixed legal-suffix list; move to merchant normalization (parser plan) when it lands.
    private val LEGAL_SUFFIX: Regex = Regex("\\b(PRIVATE LIMITED|PVT\\.? LTD\\.?|LIMITED|LTD\\.?|LLP|INC\\.?)\\s*$")

    data class Candidate(
        val id: String,
        val accountId: String?,
        val sourceBankCode: String?,
        val merchantName: String?,
        val occurredAtEpochMs: Long,
        val isTimeUnknown: Boolean
    )

    fun findMatchId(
        accountId: String?,
        sourceBankCode: String?,
        merchantName: String?,
        occurredAtEpochMs: Long,
        isTimeUnknown: Boolean,
        candidates: List<Candidate>
    ): String? {
        return candidates
            .filter { candidate ->
                isSameSource(accountId, sourceBankCode, candidate) &&
                    isCloseInTime(occurredAtEpochMs, isTimeUnknown, candidate) &&
                    isSimilarMerchant(merchantName, candidate.merchantName)
            }
            .minByOrNull { candidate -> abs(occurredAtEpochMs - candidate.occurredAtEpochMs) }
            ?.id
    }

    // Two identified accounts must agree. A row without an account (no digits in the
    // alert, e.g. WhatsApp or a repayment SMS) can only match within the same bank.
    private fun isSameSource(accountId: String?, sourceBankCode: String?, candidate: Candidate): Boolean {
        if (accountId != null && candidate.accountId != null) {
            return accountId == candidate.accountId
        }
        val bank: String = sourceBankCode.orEmpty().trim()
        return bank.isNotEmpty() && bank.equals(candidate.sourceBankCode.orEmpty().trim(), ignoreCase = true)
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

    internal fun normalizeMerchant(value: String?): String {
        val upper: String = value.orEmpty().uppercase(Locale.ROOT).trim()
        val withoutPrefix: String = upper.replaceFirst(GATEWAY_PREFIX, "")
        val withoutSuffix: String = withoutPrefix.replace(LEGAL_SUFFIX, "")
        return withoutSuffix.filter { char -> char.isLetterOrDigit() }
    }

    private fun istDate(epochMs: Long): LocalDate {
        return Instant.ofEpochMilli(epochMs)
            .atZone(StatementLineMatcher.IST)
            .toLocalDate()
    }
}
