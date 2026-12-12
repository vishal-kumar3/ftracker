package com.ftracker.mobile.core.transactions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CaptureFactsExtractorTest {
    @Test
    fun extractsDebitVpaReferenceAndMerchantSource(): Unit {
        val actualFacts: CaptureFacts = CaptureFactsExtractor.extract(
            text = "Rs.250.00 debited from A/c XX1234 via UPI to asha.test@okaxis. UPI Ref 600000001357.",
            type = TransactionType.DEBIT,
            reference = "600000001357",
            ownDigits = "1234",
            merchantRaw = "ASHA TEST",
            merchantSource = CaptureFactsExtractor.SOURCE_PATTERN
        )
        assertEquals("asha.test@okaxis", actualFacts.payeeVpa)
        assertEquals("UPI", actualFacts.referenceKind)
        assertEquals("ASHA TEST", actualFacts.merchantRaw)
        assert(actualFacts.fieldSourceJson!!.contains("\"payeeVpa\":\"TEXT\""))
        assert(actualFacts.fieldSourceJson!!.contains("\"merchantRaw\":\"PATTERN\""))
        assertNull(actualFacts.payerVpa)
    }

    @Test
    fun extractsCreditPayerAndIfsc(): Unit {
        val actualFacts: CaptureFacts = CaptureFactsExtractor.extract(
            text = "Rs.500.00 credited to A/c XX8899 from 9000001357@ybl. UPI Ref 600000001358",
            type = TransactionType.CREDIT,
            reference = "600000001358",
            ownDigits = "8899",
            merchantRaw = null,
            merchantSource = CaptureFactsExtractor.SOURCE_STORED
        )
        assertEquals("9000001357@ybl", actualFacts.payerVpa)
        assertNull(actualFacts.payeeVpa)
        assertEquals("UPI", actualFacts.referenceKind)
    }

    @Test
    fun avoidsEmailAddressInPayeeVpaField(): Unit {
        val actualFacts: CaptureFacts = CaptureFactsExtractor.extract(
            text = "Mail care@sample.com about Rs.10.00 debited from A/c XX1234",
            type = TransactionType.DEBIT,
            reference = null,
            ownDigits = "1234",
            merchantRaw = null,
            merchantSource = CaptureFactsExtractor.SOURCE_TEXT
        )
        assertNull(actualFacts.payeeVpa)
    }

    @Test
    fun doesNotGuessCounterpartyMaskWithoutOwnDigits(): Unit {
        val actualFacts: CaptureFacts = CaptureFactsExtractor.extract(
            text = "Rs.100.00 debited from A/c XX1234 to A/c XX2468",
            type = TransactionType.DEBIT,
            reference = null,
            ownDigits = null,
            merchantRaw = null,
            merchantSource = CaptureFactsExtractor.SOURCE_TEXT
        )
        assertNull(actualFacts.payeeAccountMask)
        assertNull(actualFacts.payerAccountMask)
    }

    @Test
    fun extractsCounterpartyMaskUtrRrnAndGateway(): Unit {
        val actualFacts: CaptureFacts = CaptureFactsExtractor.extract(
            text = "Rs.100.00 transferred from A/c XX357 to A/c XX2468 via IMPS UTR N12345678901. RRN 412345678901. RAZ*SHOP Order ID ORD-77881",
            type = TransactionType.TRANSFER,
            reference = "N12345678901",
            ownDigits = "1357",
            merchantRaw = "RAZ*SHOP",
            merchantSource = CaptureFactsExtractor.SOURCE_PATTERN
        )
        assertEquals("XX2468", actualFacts.payeeAccountMask)
        assertEquals("N12345678901", actualFacts.utr)
        assertEquals("412345678901", actualFacts.rrn)
        assertEquals("ORD-77881", actualFacts.orderId)
        assertEquals("RAZ*SHOP", actualFacts.gatewayDescriptor)
    }
}
