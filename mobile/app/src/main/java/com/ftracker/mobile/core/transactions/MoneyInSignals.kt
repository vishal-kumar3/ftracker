package com.ftracker.mobile.core.transactions

import java.util.Locale

enum class CaptureKind {
    REFUND,
    CASHBACK,
    REPAYMENT,
    BILL_PAYMENT,
    OTHER
}

/**
 * Classifies refund / cashback / repayment / bill-payment vs ordinary money-in.
 * Used at capture to tag, auto-categorize, and auto-approve those kinds.
 */
object MoneyInSignals {
    fun isRefundText(text: String): Boolean {
        return classify(text) == CaptureKind.REFUND
    }

    fun classify(text: String): CaptureKind {
        val lowerText: String = text.lowercase(Locale.US)
        if (isRefund(lowerText)) {
            return CaptureKind.REFUND
        }
        if (isCashback(lowerText)) {
            return CaptureKind.CASHBACK
        }
        if (isRepayment(lowerText)) {
            return CaptureKind.REPAYMENT
        }
        if (isBillPayment(lowerText)) {
            return CaptureKind.BILL_PAYMENT
        }
        return CaptureKind.OTHER
    }

    fun tagFor(kind: CaptureKind): String? {
        return when (kind) {
            CaptureKind.REFUND -> TAG_REFUND
            CaptureKind.CASHBACK -> TAG_CASHBACK
            CaptureKind.REPAYMENT -> TAG_REPAYMENT
            CaptureKind.BILL_PAYMENT -> TAG_BILL_PAYMENT
            CaptureKind.OTHER -> null
        }
    }

    fun categoryIdFor(kind: CaptureKind): String? {
        return when (kind) {
            CaptureKind.REFUND -> "refund"
            CaptureKind.CASHBACK -> "cashback"
            CaptureKind.REPAYMENT -> "repayment"
            CaptureKind.BILL_PAYMENT -> "bills"
            CaptureKind.OTHER -> null
        }
    }

    const val MIN_AUTO_APPROVE_CONFIDENCE: Double = 0.70

    // Cashback and repayments with no identified account go to Inbox: without digits
    // they cannot be deduped against an account or linked to a card (parser plan E).
    // User-template hits stay at 0.60, so they wait in Inbox even for refund/cashback/repayment.
    fun shouldAutoApprove(kind: CaptureKind, hasAccount: Boolean, confidence: Double = 1.0): Boolean {
        if (confidence < MIN_AUTO_APPROVE_CONFIDENCE) {
            return false
        }
        return when (kind) {
            CaptureKind.OTHER -> false
            CaptureKind.CASHBACK, CaptureKind.REPAYMENT -> hasAccount
            CaptureKind.REFUND, CaptureKind.BILL_PAYMENT -> true
        }
    }

    private fun isRefund(lowerText: String): Boolean {
        if (REFUND_BLOCKERS.any { blocker -> lowerText.contains(blocker) }) {
            return false
        }
        return REFUND_SIGNALS.any { signal -> lowerText.contains(signal) }
    }

    private fun isCashback(lowerText: String): Boolean {
        if (lowerText.contains("cashback offer")) {
            return false
        }
        return lowerText.contains("cashback")
    }

    private fun isRepayment(lowerText: String): Boolean {
        return lowerText.contains("repayment") ||
            lowerText.contains("payment received") ||
            lowerText.contains("credited to your card") ||
            CARD_PAYMENT_SUCCESSFUL.containsMatchIn(lowerText)
    }

    private fun isBillPayment(lowerText: String): Boolean {
        return lowerText.contains("bill payment") ||
            CC_BILLPAY.containsMatchIn(lowerText) ||
            lowerText.contains("towards your credit card") ||
            lowerText.contains("credit card bill") ||
            (lowerText.contains("payment of") && lowerText.contains("credit card") && !isSpendOnCard(lowerText))
    }

    // "UPI payment of Rs.60 to SAMPLE CAFE using your slice credit card" is a spend made with the card,
    // not a payment of the card bill, so it must stay a normal reviewed debit.
    private fun isSpendOnCard(lowerText: String): Boolean = SPEND_USING_CARD.containsMatchIn(lowerText)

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
    private val CARD_PAYMENT_SUCCESSFUL: Regex = Regex("""credit\s+card\s+payment\s+(?:was|is|has\s+been)\s+successful""")
    private val SPEND_USING_CARD: Regex = Regex("""\b(?:using|via|with)\s+(?:your\s+)?(?:[a-z]+\s+)?credit\s+card""")
    private val CC_BILLPAY: Regex = Regex("""\bcc\s*bill\s*pay\b""")
    const val TAG_REFUND: String = "refund"
    const val TAG_CASHBACK: String = "cashback"
    const val TAG_REPAYMENT: String = "repayment"
    const val TAG_BILL_PAYMENT: String = "bill_payment"
}
