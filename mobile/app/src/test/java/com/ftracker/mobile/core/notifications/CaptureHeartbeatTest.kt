package com.ftracker.mobile.core.notifications

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CaptureHeartbeatTest {
    @Test
    fun isLikelyAliveRequiresEnabledAndConnectedAtLeastAsNewAsDisconnect(): Unit {
        assertFalse(
            CaptureHeartbeat.isLikelyAlive(
                enabledInSettings = false,
                connectedAtEpochMs = 200L,
                disconnectedAtEpochMs = 100L
            )
        )
        assertFalse(
            CaptureHeartbeat.isLikelyAlive(
                enabledInSettings = true,
                connectedAtEpochMs = 100L,
                disconnectedAtEpochMs = 200L
            )
        )
        assertTrue(
            CaptureHeartbeat.isLikelyAlive(
                enabledInSettings = true,
                connectedAtEpochMs = 200L,
                disconnectedAtEpochMs = 100L
            )
        )
        assertTrue(
            CaptureHeartbeat.isLikelyAlive(
                enabledInSettings = true,
                connectedAtEpochMs = 0L,
                disconnectedAtEpochMs = 0L
            )
        )
    }
}
