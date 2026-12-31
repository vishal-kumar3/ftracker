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
        "voucher",
        "payment reminder",
        "bill payment is due",
        "points worth"
    )
    private val orderConfirmSignal: Regex = Regex(
        """\border\s*#|\border is confirmed\b|\border confirmation\b""",
        RegexOption.IGNORE_CASE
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
        val lowerText: String = text.lowercase(Locale.US)
        if (SenderRegistry.isPromotionalHeader(input.title)) {
            return NoiseReason.PROMO
        }
        val isTrusted: Boolean = isTrustedBankSender(input)
        // Reward-point statements name a bank, so they would otherwise skip the promo veto.
        if (lowerText.contains("points worth") || lowerText.contains("payment reminder")) {
            return NoiseReason.PROMO
        }
        if (isTrusted && !hasAccountMask && !hasCompletedPayment &&
            (hasHardPromotionalSignal(lowerText) || orderConfirmSignal.containsMatchIn(text))
        ) {
            return NoiseReason.PROMO
        }
        if (hasAccountMask || isTrusted) {
            return null
        }
        if (input.sourcePackage in denylistedPackages) {
            return NoiseReason.DENYLISTED_APP
        }
        if (hasHardPromotionalSignal(lowerText) || orderConfirmSignal.containsMatchIn(text)) {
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
