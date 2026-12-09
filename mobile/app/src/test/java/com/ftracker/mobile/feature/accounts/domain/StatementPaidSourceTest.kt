package com.ftracker.mobile.feature.accounts.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatementPaidSourceTest {
    @Test
    fun paidExactlyByLinkedRepaymentsIsDetected(): Unit {
        assertTrue(StatementPaidSource.isPaidByRepayment(isPaid = true, paidMinor = 123_400L, linkedMinor = 123_400L))
    }

    @Test
    fun handMarkedPaidOrNoLinksOrNotPaidIsNot(): Unit {
        // Marked paid by hand over a partial repayment: paid is the full total, links cover less.
        assertFalse(StatementPaidSource.isPaidByRepayment(true, 123_400L, 50_000L))
        assertFalse(StatementPaidSource.isPaidByRepayment(true, 123_400L, 0L))
        assertFalse(StatementPaidSource.isPaidByRepayment(false, 123_400L, 123_400L))
    }
}
