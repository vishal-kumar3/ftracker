package com.ftracker.mobile.feature.accounts.reminders

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class StatementDueNotificationCopyTest {
    @Test
    fun notificationBodyAmount_usesPaiseMoneyFormatsNotFloat(): Unit {
        val actual: String = StatementDueScheduler.notificationBodyAmount(
            totalDueMinor = 125000L
        )
        val floatPath: String = String.format(Locale.US, "%.2f", 125000L / 100.0)
        assertFalse(actual == floatPath)
        assertEquals(
            com.ftracker.mobile.core.ui.MoneyFormats.formatAbsolute(
                amountMinor = 125000L,
                currencyCode = "INR"
            ),
            actual
        )
    }
}
