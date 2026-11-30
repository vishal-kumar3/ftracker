package com.ftracker.mobile.feature.transactions.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

// Re-posts under a new key are matched by TransactionInboxDaoTest (capture + findAlertRepost).
class AlertFingerprintTest {
    private val inputPackage: String = "com.google.android.gm"
    private val inputTitle: String = "Sample Bank"
    private val inputText: String = "Rs.250.00 spent on card XX1234 at SAMPLE SHOP"

    @Test
    fun sameKeyAndContentIsOneFingerprint(): Unit {
        val expected: String = AlertFingerprint.create(inputPackage, "key-1", inputTitle, inputText)
        val actual: String = AlertFingerprint.create(inputPackage, "key-1", inputTitle, inputText)
        assertEquals(expected, actual)
    }

    @Test
    fun anyFieldChangeIsANewFingerprint(): Unit {
        val first: String = AlertFingerprint.create(inputPackage, "key-1", inputTitle, inputText)
        assertNotEquals(first, AlertFingerprint.create(inputPackage, "key-2", inputTitle, inputText))
        assertNotEquals(first, AlertFingerprint.create(inputPackage, "key-1", inputTitle, "$inputText."))
        assertNotEquals(first, AlertFingerprint.create("com.whatsapp", "key-1", inputTitle, inputText))
    }
}
