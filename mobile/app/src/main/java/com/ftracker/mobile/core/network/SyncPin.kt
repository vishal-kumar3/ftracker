package com.ftracker.mobile.core.network

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Clock
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class SyncPin(
    private val secureRandom: SecureRandom = SecureRandom(),
    private val clock: Clock = Clock.systemUTC()
) {
    private var expectedPin: String? = null
    private val failedAttempts: AtomicInteger = AtomicInteger(0)
    private val lockedUntilEpochMs: AtomicLong = AtomicLong(0L)

    fun rotate(): String {
        val nextPin: String = secureRandom.nextInt(PIN_UPPER_BOUND)
            .toString()
            .padStart(PIN_LENGTH, '0')
        expectedPin = nextPin
        failedAttempts.set(0)
        lockedUntilEpochMs.set(0L)
        return nextPin
    }

    fun clear(): Unit {
        expectedPin = null
        failedAttempts.set(0)
        lockedUntilEpochMs.set(0L)
    }

    fun isLocked(): Boolean {
        return clock.millis() < lockedUntilEpochMs.get()
    }

    fun verify(candidate: String): PinVerificationResult {
        val nowEpochMs: Long = clock.millis()
        if (nowEpochMs < lockedUntilEpochMs.get()) {
            return PinVerificationResult.Locked
        }
        val expected: String = expectedPin ?: return PinVerificationResult.Rejected
        if (!isConstantTimeEqual(expected, candidate)) {
            val attemptCount: Int = failedAttempts.incrementAndGet()
            if (attemptCount >= MAX_FAILED_ATTEMPTS) {
                lockedUntilEpochMs.set(nowEpochMs + LOCKOUT_DURATION_MS)
                failedAttempts.set(0)
                return PinVerificationResult.Locked
            }
            return PinVerificationResult.Rejected
        }
        failedAttempts.set(0)
        lockedUntilEpochMs.set(0L)
        return PinVerificationResult.Accepted
    }

    private fun isConstantTimeEqual(expected: String, candidate: String): Boolean {
        val expectedBytes: ByteArray = expected.toByteArray(StandardCharsets.UTF_8)
        val candidateBytes: ByteArray = candidate.toByteArray(StandardCharsets.UTF_8)
        if (expectedBytes.size != candidateBytes.size) {
            return false
        }
        return MessageDigest.isEqual(expectedBytes, candidateBytes)
    }

    companion object {
        private const val PIN_LENGTH: Int = 4
        private const val PIN_UPPER_BOUND: Int = 10_000
        private const val MAX_FAILED_ATTEMPTS: Int = 5
        private const val LOCKOUT_DURATION_MS: Long = 30_000L
    }
}

sealed interface PinVerificationResult {
    data object Accepted : PinVerificationResult
    data object Rejected : PinVerificationResult
    data object Locked : PinVerificationResult
}
