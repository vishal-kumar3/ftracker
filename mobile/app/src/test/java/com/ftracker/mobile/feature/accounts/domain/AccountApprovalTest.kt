package com.ftracker.mobile.feature.accounts.domain

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccountApprovalTest {
    @Test
    fun creditCardNeedsPositiveLimit(): Unit {
        assertFalse(AccountApproval.canApprove("CREDIT_CARD", null))
        assertFalse(AccountApproval.canApprove("CREDIT_CARD", 0L))
        assertTrue(AccountApproval.canApprove("CREDIT_CARD", 100L))
    }

    @Test
    fun bankAccountDoesNotNeedLimit(): Unit {
        assertTrue(AccountApproval.canApprove("BANK", null))
    }
}
