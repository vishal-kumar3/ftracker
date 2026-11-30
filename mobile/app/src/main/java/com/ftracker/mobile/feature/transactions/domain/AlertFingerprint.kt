package com.ftracker.mobile.feature.transactions.domain

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Exact-duplicate rules for a captured notification.
 *
 * - [create] is the stored unique key: package + notification key + title + text, so a
 *   re-post of the same notification (same key, any time later) refreshes one alert.
 * - [REPOST_WINDOW_MS]: the same package + title + text under a *different* key, posted
 *   within this window, is also one alert. Gmail re-posts one email under a new key.
 *   Further apart, the same text is a new event (a repeated ₹100 credit).
 */
object AlertFingerprint {
    const val REPOST_WINDOW_MS: Long = 60_000L

    fun create(sourcePackage: String, notificationKey: String, title: String, text: String): String {
        val payload: String = listOf(sourcePackage, notificationKey, title, text)
            .joinToString(separator = "\u0000")
        val digest: ByteArray = MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
    }
}
