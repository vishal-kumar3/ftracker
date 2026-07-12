package com.ftracker.mobile.core.network

import java.security.SecureRandom
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SyncPinTest {
    @Test
    fun rotateProducesFourDigitPin(): Unit {
        val pin: SyncPin = SyncPin(secureRandom = SecureRandom(byteArrayOf(1, 2, 3, 4)))
        val value: String = pin.rotate()
        assertEquals(4, value.length)
        assertTrue(value.all { character -> character.isDigit() })
    }

    @Test
    fun verifyAcceptsCurrentPin(): Unit {
        val pin: SyncPin = SyncPin()
        val value: String = pin.rotate()
        assertEquals(PinVerificationResult.Accepted, pin.verify(value))
    }

    @Test
    fun verifyRejectsWrongPin(): Unit {
        val pin: SyncPin = SyncPin()
        pin.rotate()
        assertEquals(PinVerificationResult.Rejected, pin.verify("0000"))
    }

    @Test
    fun fiveFailuresLockPin(): Unit {
        val clock: MutableClock = MutableClock(Instant.parse("2026-07-13T00:00:00Z"))
        val pin: SyncPin = SyncPin(clock = clock)
        pin.rotate()
        repeat(4) {
            assertEquals(PinVerificationResult.Rejected, pin.verify("1111"))
        }
        assertEquals(PinVerificationResult.Locked, pin.verify("1111"))
        assertTrue(pin.isLocked())
        clock.advanceMillis(29_000L)
        assertEquals(PinVerificationResult.Locked, pin.verify("1111"))
        clock.advanceMillis(1_000L)
        assertFalse(pin.isLocked())
        assertEquals(PinVerificationResult.Rejected, pin.verify("1111"))
    }

    @Test
    fun clearInvalidatesPin(): Unit {
        val pin: SyncPin = SyncPin()
        val value: String = pin.rotate()
        pin.clear()
        assertEquals(PinVerificationResult.Rejected, pin.verify(value))
    }

    private class MutableClock(
        private var instant: Instant
    ) : Clock() {
        override fun getZone(): ZoneOffset {
            return ZoneOffset.UTC
        }

        override fun withZone(zone: java.time.ZoneId): Clock {
            return this
        }

        override fun instant(): Instant {
            return instant
        }

        fun advanceMillis(deltaMs: Long): Unit {
            instant = instant.plusMillis(deltaMs)
        }
    }
}
