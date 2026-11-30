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
    // Payment-gateway descriptor before '*', e.g. "RSP*SHOP" on a card SMS vs "SHOP" on the
    // email. Known codes only: a brand prefix ("ZOMATO*ORDER") must keep its brand.
    // ponytail: fixed list; add a code when a real card SMS shows a new gateway.
    private val GATEWAY_PREFIX: Regex =
        Regex("^(RSP|RZP|RAZ|RAZORPAY|PYU|PAYU|CCA|CCAV|BD|BDSK|PTM|EBS|CF|CASHFREE|JP|JUSPAY)\\s*\\*\\s*")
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
                    isSimilarMerchant(merchantName, candidate.merchantName) &&
                    hasEnoughEvidence(accountId, merchantName, isTimeUnknown, candidate)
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

    // Matching on bank alone is weak: a date-only row then spans the whole IST day, so it
    // also needs a merchant on both rows. Identified accounts keep the original rule.
    private fun hasEnoughEvidence(
        accountId: String?,
        merchantName: String?,
        isTimeUnknown: Boolean,
        candidate: Candidate
    ): Boolean {
        val isBankOnly: Boolean = accountId == null || candidate.accountId == null
        if (!isBankOnly || (!isTimeUnknown && !candidate.isTimeUnknown)) {
            return true
        }
        return !merchantName.isNullOrBlank() && !candidate.merchantName.isNullOrBlank()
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
        val raw: String = upper.filter { char -> char.isLetterOrDigit() }
        val stripped: String = upper.replaceFirst(GATEWAY_PREFIX, "")
            .replace(LEGAL_SUFFIX, "")
            .filter { char -> char.isLetterOrDigit() }
        // A cut-off "RSP*" or a bare "LIMITED" would strip to nothing and match everything.
        return if (stripped.length >= MIN_SUBSTRING_LENGTH) stripped else raw
    }

    private fun istDate(epochMs: Long): LocalDate {
        return Instant.ofEpochMilli(epochMs)
            .atZone(StatementLineMatcher.IST)
            .toLocalDate()
    }
}
