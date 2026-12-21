package com.ftracker.mobile.feature.counterparties.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class CounterpartyCopyTest {
    @Test
    fun vpaIsShownInFull(): Unit {
        val actual: String = CounterpartyCopy.identifierLabel(
            CounterpartyCopy.VPA,
            "asha.test@okaxis"
        )
        assertEquals("asha.test@okaxis", actual)
    }
    @Test
    fun nameAliasesAreGroupedTogether(): Unit {
        val actual: List<CounterpartyIdentifierGroup> = CounterpartyCopy.groupedIdentifiers(
            listOf(
                CounterpartyIdentifierLabel(CounterpartyCopy.VPA, "asha.test@okaxis"),
                CounterpartyIdentifierLabel(CounterpartyCopy.NAME_ALIAS, "sample shop"),
                CounterpartyIdentifierLabel(CounterpartyCopy.NAME_ALIAS, "sample shop pvt"),
                CounterpartyIdentifierLabel(CounterpartyCopy.ACCOUNT_MASK_IFSC, "XX2468|SAMP0001234")
            )
        )
        val aliases: CounterpartyIdentifierGroup = actual.single { group ->
            group.idType == CounterpartyCopy.NAME_ALIAS
        }
        assertEquals(listOf("sample shop", "sample shop pvt"), aliases.labels)
        assertEquals(1, actual.count { group -> group.idType == CounterpartyCopy.NAME_ALIAS })
        assertEquals("asha.test@okaxis", actual.single { group -> group.idType == CounterpartyCopy.VPA }.labels.single())
    }
    @Test
    fun accountMaskIfscUsesMiddleDot(): Unit {
        val actual: String = CounterpartyCopy.identifierLabel(
            CounterpartyCopy.ACCOUNT_MASK_IFSC,
            "XX2468|SAMP0001234"
        )
        assertEquals("XX2468 · SAMP0001234", actual)
    }
}
