package com.ftracker.mobile.feature.transactions.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PossibleDuplicateMatcherTest {
    private val candidate = PossibleDuplicateMatcher.Candidate(
        id = "twin",
        accountId = "hdfc-1234",
        merchantName = "BIGBASKET",
        occurredAtEpochMs = 1_000_000L,
        isTimeUnknown = false
    )

    @Test
    fun requiresSameAccountAndSimilarMerchant(): Unit {
        assertNull(find(accountId = "sbi-1234", merchantName = "BIGBASKET"))
        assertNull(find(accountId = "hdfc-1234", merchantName = "SWIGGY"))
        assertEquals("twin", find(accountId = "hdfc-1234", merchantName = "BIGBASKET"))
    }

    @Test
    fun requiresCloseTimeUnlessTimeIsUnknown(): Unit {
        assertNull(find(accountId = "hdfc-1234", merchantName = "BIGBASKET", occurredAtEpochMs = 1_000_000L + 120_001L))
        assertEquals(
            "twin",
            find(
                accountId = "hdfc-1234",
                merchantName = "BIGBASKET",
                occurredAtEpochMs = 1_000_000L + 3_600_000L,
                isTimeUnknown = true
            )
        )
    }

    @Test
    fun doesNotMatchUnknownAccount(): Unit {
        assertNull(find(accountId = null, merchantName = "BIGBASKET"))
    }

    @Test
    fun choosesClosestMatchingCandidate(): Unit {
        val candidates: List<PossibleDuplicateMatcher.Candidate> = listOf(
            candidate.copy(id = "early", occurredAtEpochMs = 1_000_000L),
            candidate.copy(id = "late", occurredAtEpochMs = 1_000_000L + 3_600_000L)
        )
        assertEquals(
            "early",
            PossibleDuplicateMatcher.findMatchId(
                accountId = "hdfc-1234",
                merchantName = "BIGBASKET",
                occurredAtEpochMs = 1_000_000L + 30_000L,
                isTimeUnknown = false,
                candidates = candidates
            )
        )
    }

    private fun find(
        accountId: String?,
        merchantName: String?,
        occurredAtEpochMs: Long = 1_000_000L,
        isTimeUnknown: Boolean = false
    ): String? {
        return PossibleDuplicateMatcher.findMatchId(
            accountId = accountId,
            merchantName = merchantName,
            occurredAtEpochMs = occurredAtEpochMs,
            isTimeUnknown = isTimeUnknown,
            candidates = listOf(candidate)
        )
    }
}
