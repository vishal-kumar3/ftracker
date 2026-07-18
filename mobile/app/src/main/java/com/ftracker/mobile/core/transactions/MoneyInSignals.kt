package com.ftracker.mobile.core.transactions

import java.util.Locale

/**
 * Detects refunds vs ordinary money-in from alert / import text.
 * Used at capture time to tag refunds so period spend can net them (G7/G8).
 */
object MoneyInSignals {
    fun isRefundText(text: String): Boolean {
        val lowerText: String = text.lowercase(Locale.US)
        if (REFUND_BLOCKERS.any { blocker -> lowerText.contains(blocker) }) {
            return false
        }
        return REFUND_SIGNALS.any { signal -> lowerText.contains(signal) }
    }

    private val REFUND_SIGNALS: List<String> = listOf(
        "refunded",
        "refund",
        "reversed",
        "reversal",
        "credited as refund"
    )
    private val REFUND_BLOCKERS: List<String> = listOf(
        "cashback offer",
        "no refund",
        "non-refundable",
        "non refundable"
    )
    const val TAG_REFUND: String = "refund"
}
