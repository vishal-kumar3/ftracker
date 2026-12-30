package com.ftracker.mobile.feature.onboarding

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FirstRunGateTest {
    @Test
    fun showsOnlyForFirstInstallWithoutAccessOrLedger(): Unit {
        assertTrue(
            FirstRunGate.shouldShow(
                hasNotificationAccess = false,
                hasLedgerRows = false,
                hasBeenSeen = false
            )
        )
        assertFalse(
            FirstRunGate.shouldShow(
                hasNotificationAccess = true,
                hasLedgerRows = false,
                hasBeenSeen = false
            )
        )
        assertFalse(
            FirstRunGate.shouldShow(
                hasNotificationAccess = false,
                hasLedgerRows = true,
                hasBeenSeen = false
            )
        )
        assertFalse(
            FirstRunGate.shouldShow(
                hasNotificationAccess = false,
                hasLedgerRows = false,
                hasBeenSeen = true
            )
        )
    }
}
