package com.ftracker.mobile.feature.notifications.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InboxCreditLimitCopyTest {
    @Test
    fun cardLabel_prefersDisplayNameThenDigits(): Unit {
        assertEquals("HDFC ••••1234", InboxCreditLimitCopy.cardLabel("HDFC ••••1234", "9999"))
        assertEquals("••••4321", InboxCreditLimitCopy.cardLabel("  ", "4321"))
        assertNull(InboxCreditLimitCopy.cardLabel(null, null))
    }
}
