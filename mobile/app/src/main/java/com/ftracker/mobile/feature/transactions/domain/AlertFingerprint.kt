package com.ftracker.mobile.feature.transactions.domain

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Exact-duplicate key for a captured notification. The notification key is left out on
 * purpose: Gmail re-posts one email under a new key, which used to store it twice.
 * The 60-second post-time bucket keeps the same text on another day (a repeated ₹100
 * credit) as its own alert.
 */
object AlertFingerprint {
    const val BUCKET_MS: Long = 60_000L

    // ponytail: two posts straddling a bucket edge still become two alerts; the
    // transaction-level possible-duplicate flag catches those. Upgrade: look up a
    // recent alert with the same text hash instead of bucketing.
    fun create(sourcePackage: String, title: String, text: String, postedAtEpochMs: Long): String {
        val bucket: Long = Math.floorDiv(postedAtEpochMs, BUCKET_MS)
        val payload: String = listOf(sourcePackage, title, text, bucket.toString())
            .joinToString(separator = "\u0000")
        val digest: ByteArray = MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
    }
}
