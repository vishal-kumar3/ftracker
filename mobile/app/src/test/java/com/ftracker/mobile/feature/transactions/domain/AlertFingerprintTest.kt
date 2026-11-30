package com.ftracker.mobile.feature.transactions.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class AlertFingerprintTest {
    private val inputPackage: String = "com.google.android.gm"
    private val inputTitle: String = "Sample Bank"
    private val inputText: String = "Rs.250.00 spent on card XX1234 at SAMPLE SHOP"
    private val inputPostedAt: Long = 1_700_000_040_000L

    @Test
    fun gmailRepostWithinASecondIsOneAlert(): Unit {
        val expectedFingerprint: String = AlertFingerprint.create(inputPackage, inputTitle, inputText, inputPostedAt)
        val actualFingerprint: String = AlertFingerprint.create(inputPackage, inputTitle, inputText, inputPostedAt + 900L)
        assertEquals(expectedFingerprint, actualFingerprint)
    }

    @Test
    fun sameTextOnAnotherDayIsANewAlert(): Unit {
        val first: String = AlertFingerprint.create(inputPackage, inputTitle, inputText, inputPostedAt)
        val nextDay: String = AlertFingerprint.create(inputPackage, inputTitle, inputText, inputPostedAt + 86_400_000L)
        assertNotEquals(first, nextDay)
    }

    @Test
    fun differentTextOrPackageIsANewAlert(): Unit {
        val first: String = AlertFingerprint.create(inputPackage, inputTitle, inputText, inputPostedAt)
        assertNotEquals(first, AlertFingerprint.create(inputPackage, inputTitle, "$inputText.", inputPostedAt))
        assertNotEquals(first, AlertFingerprint.create("com.whatsapp", inputTitle, inputText, inputPostedAt))
    }
}
