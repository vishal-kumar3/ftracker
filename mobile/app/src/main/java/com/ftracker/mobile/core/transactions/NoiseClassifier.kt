package com.ftracker.mobile.core.transactions

import java.util.Locale

enum class NoiseReason {
    OTP,
    PROMO,
    DENYLISTED_APP,
    BUNDLE_LINE
}

object NoiseClassifier {
    // ponytail: keep a fixed, corpus-backed list; add app configuration only if the list grows materially.
    private val denylistedPackages: Set<String> = setOf(
        "com.application.zomato",
        "com.google.android.calendar",
        "com.whatsapp"
    )
    private val otpSignal: Regex = Regex(
        """\b(?:otp|one[\s-]?time\s+password)\b""",
        RegexOption.IGNORE_CASE
    )
    private val amountPromoSignal: Regex = Regex(
        """\bget\s+(?:₹|rs\.?|inr)\s*[0-9,]+(?:\.[0-9]{1,2})?""",
        RegexOption.IGNORE_CASE
    )
    private val softPromoSignal: Regex = Regex(
        """\b(?:wishes|shipped)\b|\border\s*#|\b[0-9]{1,3}%\s*off\b""",
        RegexOption.IGNORE_CASE
    )
    private val hardPromotionalSignals: List<String> = listOf(
        "cashback offer",
        "apply now",
        "pre-approved",
        "pre approved",
        "voucher"
    )
    private val softPromotionalSignals: List<String> = listOf(
        "offer",
        "sale",
        "discount"
    )

    fun isTrustedBankSender(input: TransactionAlertInput): Boolean {
        val sender: SenderMatch? = SenderRegistry.resolve(input.title, input.sourcePackage)
        return sender?.isTrusted == true && sender.bankCode != null
    }

    fun hasHardPromotionalSignal(lowerText: String): Boolean {
        return hardPromotionalSignals.any { signal -> lowerText.contains(signal) } ||
            amountPromoSignal.containsMatchIn(lowerText)
    }

    fun hasSoftPromotionalSignal(lowerText: String): Boolean {
        return softPromotionalSignals.any { signal -> lowerText.contains(signal) } ||
            softPromoSignal.containsMatchIn(lowerText)
    }

    fun vetoReason(
        input: TransactionAlertInput,
        text: String,
        hasAccountMask: Boolean,
        hasCompletedPayment: Boolean
    ): NoiseReason? {
        if (hasAccountMask || isTrustedBankSender(input)) {
            return null
        }
        if (input.sourcePackage in denylistedPackages) {
            return NoiseReason.DENYLISTED_APP
        }
        val lowerText: String = text.lowercase(Locale.US)
        if (hasHardPromotionalSignal(lowerText)) {
            return NoiseReason.PROMO
        }
        if (!hasCompletedPayment && hasSoftPromotionalSignal(lowerText)) {
            return NoiseReason.PROMO
        }
        return null
    }

    fun labelReason(text: String): NoiseReason? {
        return if (otpSignal.containsMatchIn(text)) NoiseReason.OTP else null
    }
}
