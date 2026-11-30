package com.ftracker.mobile.feature.transactions.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PossibleDuplicateMatcherTest {
    private val candidate = PossibleDuplicateMatcher.Candidate(
        id = "twin",
        accountId = "hdfc-1234",
        sourceBankCode = "HDFC",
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
    fun matchesMissingAccountOnlyWithinTheSameBank(): Unit {
        assertEquals("twin", find(accountId = null, merchantName = "BIGBASKET", sourceBankCode = "hdfc"))
        assertNull(find(accountId = null, merchantName = "BIGBASKET", sourceBankCode = "ICICI"))
        assertNull(find(accountId = null, merchantName = "BIGBASKET", sourceBankCode = null))
        val inputAccountless: PossibleDuplicateMatcher.Candidate = candidate.copy(accountId = null)
        val actualId: String? = PossibleDuplicateMatcher.findMatchId(
            accountId = "hdfc-1234",
            sourceBankCode = "HDFC",
            merchantName = "BIGBASKET",
            occurredAtEpochMs = 1_000_000L,
            isTimeUnknown = false,
            candidates = listOf(inputAccountless)
        )
        assertEquals("twin", actualId)
    }

    @Test
    fun accountlessMatchStillNeedsCloseTimeAndMerchant(): Unit {
        assertNull(find(accountId = null, merchantName = "SWIGGY"))
        assertNull(find(accountId = null, merchantName = "BIGBASKET", occurredAtEpochMs = 1_000_000L + 120_001L))
    }

    @Test
    fun matchesGatewayPrefixAndLegalSuffix(): Unit {
        val inputEmail: PossibleDuplicateMatcher.Candidate = candidate.copy(merchantName = "SAMPLE SHOP PRIVATE LIMITED")
        val actualId: String? = PossibleDuplicateMatcher.findMatchId(
            accountId = "hdfc-1234",
            sourceBankCode = "HDFC",
            merchantName = "RSP*SAMPLE SHOP PRI",
            occurredAtEpochMs = 1_000_000L + 60_000L,
            isTimeUnknown = false,
            candidates = listOf(inputEmail)
        )
        assertEquals("twin", actualId)
    }

    @Test
    fun normalizesMerchantNames(): Unit {
        assertEquals("SAMPLESHOP", PossibleDuplicateMatcher.normalizeMerchant("RSP*Sample Shop"))
        assertEquals("SAMPLESHOP", PossibleDuplicateMatcher.normalizeMerchant("PYU * SAMPLE SHOP PVT LTD"))
        assertEquals("SAMPLESTORE", PossibleDuplicateMatcher.normalizeMerchant("Sample Store Ltd."))
        assertEquals("SAMPLELIMITEDEDITION", PossibleDuplicateMatcher.normalizeMerchant("Sample Limited Edition"))
        assertEquals("ZOMATOORDER", PossibleDuplicateMatcher.normalizeMerchant("ZOMATO*ORDER"))
        assertEquals("ABCD", PossibleDuplicateMatcher.normalizeMerchant("AB*CD"))
        assertEquals("RSP", PossibleDuplicateMatcher.normalizeMerchant("RSP*"))
        assertEquals("LIMITED", PossibleDuplicateMatcher.normalizeMerchant("Limited"))
    }

    @Test
    fun bankOnlyDateOnlyMatchNeedsMerchantsOnBothRows(): Unit {
        val inputNoMerchant: PossibleDuplicateMatcher.Candidate =
            candidate.copy(accountId = null, merchantName = null, isTimeUnknown = true)
        val actualWithoutMerchant: String? = PossibleDuplicateMatcher.findMatchId(
            accountId = null,
            sourceBankCode = "HDFC",
            merchantName = null,
            occurredAtEpochMs = 1_000_000L + 5L * 3_600_000L,
            isTimeUnknown = false,
            candidates = listOf(inputNoMerchant)
        )
        assertNull(actualWithoutMerchant)
        val actualWithMerchant: String? = PossibleDuplicateMatcher.findMatchId(
            accountId = null,
            sourceBankCode = "HDFC",
            merchantName = "BIGBASKET",
            occurredAtEpochMs = 1_000_000L + 5L * 3_600_000L,
            isTimeUnknown = false,
            candidates = listOf(candidate.copy(accountId = null, isTimeUnknown = true))
        )
        assertEquals("twin", actualWithMerchant)
        val actualTimedNoMerchant: String? = PossibleDuplicateMatcher.findMatchId(
            accountId = null,
            sourceBankCode = "HDFC",
            merchantName = null,
            occurredAtEpochMs = 1_000_000L + 30_000L,
            isTimeUnknown = false,
            candidates = listOf(candidate.copy(accountId = null, merchantName = null))
        )
        assertEquals("twin", actualTimedNoMerchant)
    }

    @Test
    fun matchesDateOnlyRowWithTimedRowOnSameDay(): Unit {
        val inputDateOnly: PossibleDuplicateMatcher.Candidate = candidate.copy(isTimeUnknown = true)
        val actualId: String? = PossibleDuplicateMatcher.findMatchId(
            accountId = "hdfc-1234",
            sourceBankCode = "HDFC",
            merchantName = "BIGBASKET",
            occurredAtEpochMs = 1_000_000L + 5L * 3_600_000L,
            isTimeUnknown = false,
            candidates = listOf(inputDateOnly)
        )
        assertEquals("twin", actualId)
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
                sourceBankCode = "HDFC",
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
        isTimeUnknown: Boolean = false,
        sourceBankCode: String? = "HDFC"
    ): String? {
        return PossibleDuplicateMatcher.findMatchId(
            accountId = accountId,
            sourceBankCode = sourceBankCode,
            merchantName = merchantName,
            occurredAtEpochMs = occurredAtEpochMs,
            isTimeUnknown = isTimeUnknown,
            candidates = listOf(candidate)
        )
    }
}
