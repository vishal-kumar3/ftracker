package com.ftracker.mobile.core.transactions

object MerchantNames {
    private val keepList: Set<String> = setOf(
        "HDFC", "UPI", "IRCTC", "PVT", "LTD", "SBI", "ICICI", "AMAZON"
    )

    /** Presentation only: never rewrite the stored merchant or rule key. */
    fun formatDisplayName(storedName: String?): String? {
        val value: String = storedName?.trim().orEmpty()
        if (value.isBlank()) return null
        return value.split(Regex("\\s+")).joinToString(" ") { word ->
            keepList.firstOrNull { kept -> kept.equals(word, ignoreCase = true) }
                ?.let { kept ->
                    if (kept == "PVT" || kept == "LTD") kept.lowercase().replaceFirstChar(Char::uppercase)
                    else kept
                }
                ?: word.lowercase().replaceFirstChar(Char::uppercase)
        }
    }

    // Payment-gateway descriptor before '*', e.g. "RAZ*SHOP" on a card alert vs "SHOP" on the
    // email. Known codes only: a brand prefix ("ZOMATO*ORDER") must keep its brand.
    // ponytail: fixed list; add a code when a real card alert shows a new gateway.
    val GATEWAY_PREFIX: Regex = Regex(
        "^(RSP|RZP|RAZ|RAZORPAY|PYU|PAYU|PAYTM|PTM|CCA|CCAV|BD|BDSK|EBS|CF|CASHFREE|JP|JUSPAY)\\s*\\*\\s*",
        RegexOption.IGNORE_CASE
    )

    /** Drops a known gateway prefix; keeps the original when nothing would be left. */
    fun stripGatewayPrefix(value: String): String {
        val stripped: String = value.replaceFirst(GATEWAY_PREFIX, "").trim()
        return stripped.ifEmpty { value }
    }
}
