package com.ftracker.mobile.core.transactions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CounterpartyNameExtractorTest {
    @Test
    fun labelledPayerAndPayeeShapesCleanToCounterpartyName(): Unit {
        assertEquals(
            "ASHA TEST",
            CounterpartyNameExtractor.extract("Received from ASHA TEST via UPI", TransactionType.CREDIT)
        )
        assertEquals(
            "SAMPLE SHOP",
            CounterpartyNameExtractor.extract("Rs.250 debited to SAMPLE SHOP UPI Ref 600000001357", TransactionType.DEBIT)
        )
    }

    @Test
    fun boilerplateAndFooterWordsAreRejected(): Unit {
        assertNull(CounterpartyNameExtractor.clean("terms and conditions"))
        assertNull(CounterpartyNameExtractor.clean("call for dispute"))
    }

    @Test
    fun merchantNamesKeepAcronymsAndTitleCaseOnlyAtDisplay(): Unit {
        assertEquals("HDFC Bank Pvt Ltd", MerchantNames.formatDisplayName("HDFC BANK PVT LTD"))
        assertEquals("Asha Test", MerchantNames.formatDisplayName("ASHA TEST"))
    }
}
