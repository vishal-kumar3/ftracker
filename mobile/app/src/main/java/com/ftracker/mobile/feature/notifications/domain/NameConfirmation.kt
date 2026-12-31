package com.ftracker.mobile.feature.notifications.domain

/** When the Inbox asks the user to check the payee name. */
object NameConfirmation {
    private const val MIN_CONFIDENCE: Double = 0.70

    fun isNeeded(merchantName: String?, confidence: Double?): Boolean =
        merchantName.isNullOrBlank() || (confidence ?: 1.0) < MIN_CONFIDENCE
}
