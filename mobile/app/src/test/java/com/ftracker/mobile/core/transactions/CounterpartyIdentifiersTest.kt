package com.ftracker.mobile.core.transactions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CounterpartyIdentifiersTest {
    @Test
    fun extractsVpaBeforeNameAlias(): Unit {
        val actual: List<IdentifierKey> = CounterpartyIdentifiers.fromText(
            "Paid to asha.test@OKAXIS via UPI",
            "Test Cafe"
        )
        assertEquals(
            listOf(
                IdentifierKey(CounterpartyIdentifiers.VPA, "asha.test@okaxis"),
                IdentifierKey(CounterpartyIdentifiers.NAME_ALIAS, "test cafe")
            ),
            actual
        )
    }
    @Test
    fun doesNotExtractEmailAddress(): Unit {
        val actual: List<IdentifierKey> = CounterpartyIdentifiers.fromText(
            "Mail sent to a.b@example.com",
            null
        )
        assertTrue(actual.isEmpty())
    }
    @Test
    fun extractsDuplicateVpaOnce(): Unit {
        val actual: List<IdentifierKey> = CounterpartyIdentifiers.fromText(
            "Pay asha.test@okaxis or asha.test@OKAXIS",
            null
        )
        assertEquals(
            listOf(IdentifierKey(CounterpartyIdentifiers.VPA, "asha.test@okaxis")),
            actual
        )
    }
    @Test
    fun normalizesNameAndDropsNonAscii(): Unit {
        val actual: String = CounterpartyIdentifiers.normalizeName("  Test   Café! ")
        assertEquals("test caf", actual)
    }
    @Test
    fun omitsShortMerchantAlias(): Unit {
        val actual: List<IdentifierKey> = CounterpartyIdentifiers.fromText("No identifiers", "X")
        assertTrue(actual.isEmpty())
    }
    @Test
    fun trailingPeriodMatchesVpa(): Unit {
        val actual: List<IdentifierKey> = CounterpartyIdentifiers.fromText("Paid to asha.test@okaxis.", null)
        assertEquals(listOf(IdentifierKey(CounterpartyIdentifiers.VPA, "asha.test@okaxis")), actual)
    }
    @Test
    fun refTextPeriodMatchesVpa(): Unit {
        val actual: List<IdentifierKey> = CounterpartyIdentifiers.fromText("Paid to x@okaxis. Ref 123", null)
        assertEquals(listOf(IdentifierKey(CounterpartyIdentifiers.VPA, "x@okaxis")), actual)
    }
    @Test
    fun twoDistinctVpasProduceNoVpaKey(): Unit {
        val actual: List<IdentifierKey> = CounterpartyIdentifiers.fromText(
            "Paid to asha.test@okaxis and x@ybl",
            null
        )
        assertTrue(actual.isEmpty())
    }
    @Test
    fun stripsUpiReferencePrefixFromVpa(): Unit {
        val actual: List<IdentifierKey> = CounterpartyIdentifiers.fromText(
            "Rs.1357.00 debited from A/c XX2468 on 15-APR for UPI/412851-asha.test@okaxis.",
            "SAMPLE SHOP"
        )
        assertEquals(
            listOf(
                IdentifierKey(CounterpartyIdentifiers.VPA, "asha.test@okaxis"),
                IdentifierKey(CounterpartyIdentifiers.NAME_ALIAS, "sample shop")
            ),
            actual
        )
    }
    @Test
    fun vpaFragmentCountsAsMissingMerchant(): Unit {
        assertTrue(CounterpartyIdentifiers.looksLikeVpaMerchant("asha", "asha.test@okaxis"))
        assertTrue(CounterpartyIdentifiers.looksLikeVpaMerchant("asha.test@okaxis", "asha.test@okaxis"))
        assertFalse(CounterpartyIdentifiers.looksLikeVpaMerchant("SAMPLE SHOP", "asha.test@okaxis"))
    }
    @Test
    fun fillsBlankVpaAndSeenAliasWithoutOverwritingChosenMerchant(): Unit {
        val aliases: List<String> = listOf("ASHA T asha", "ASHA T")
        assertTrue(
            CounterpartyIdentifiers.shouldFillLinkedMerchant(null, "asha.test@okaxis", aliases)
        )
        assertTrue(
            CounterpartyIdentifiers.shouldFillLinkedMerchant(
                "asha.test@okaxis",
                "asha.test@okaxis",
                aliases
            )
        )
        assertTrue(
            CounterpartyIdentifiers.shouldFillLinkedMerchant(
                "ASHA T asha",
                "asha.test@okaxis",
                aliases
            )
        )
        assertTrue(
            CounterpartyIdentifiers.shouldFillLinkedMerchant("ASHA T", "asha.test@okaxis", aliases)
        )
        assertFalse(
            CounterpartyIdentifiers.shouldFillLinkedMerchant(
                "SAMPLE SHOP",
                "asha.test@okaxis",
                aliases
            )
        )
    }
    @Test
    fun statementNarrationExtractsTruncatedVpa(): Unit {
        val actual: List<IdentifierKey> = CounterpartyIdentifiers.fromStatementText(
            "UPI/DR/600000001357/TESTMERC/SAMP/asha.test@ok/UPI"
        )
        assertEquals(
            listOf(IdentifierKey(CounterpartyIdentifiers.VPA, "asha.test@ok")),
            actual
        )
    }
    @Test
    fun statementNarrationExtractsPhone(): Unit {
        val actual: List<IdentifierKey> = CounterpartyIdentifiers.fromStatementText(
            "UPI/DR/600000001357/TESTMERC/SAMP/9000001357/UPI"
        )
        assertEquals(
            listOf(IdentifierKey(CounterpartyIdentifiers.PHONE, "9000001357")),
            actual
        )
    }
    @Test
    fun statementUtrIsNotAPhone(): Unit {
        val actual: List<IdentifierKey> = CounterpartyIdentifiers.fromStatementText(
            "UPI/DR/600000001357/TESTMERC/SAMP/UPI"
        )
        assertTrue(actual.isEmpty())
    }
    @Test
    fun statementTextDoesNotExtractNameAlias(): Unit {
        val actual: List<IdentifierKey> = CounterpartyIdentifiers.fromStatementText(
            "UPI/DR/600000001357/TESTMERC/SAMP/UPI"
        )
        assertTrue(actual.none { key -> key.idType == CounterpartyIdentifiers.NAME_ALIAS })
    }
    @Test
    fun statementPhoneVpaIsNotAlsoAPhone(): Unit {
        val actual: List<IdentifierKey> = CounterpartyIdentifiers.fromStatementText(
            "UPI/DR/600000001357/TESTMERC/SAMP/9000001357@ybl/UPI"
        )
        assertEquals(
            listOf(IdentifierKey(CounterpartyIdentifiers.VPA, "9000001357@ybl")),
            actual
        )
    }
}
