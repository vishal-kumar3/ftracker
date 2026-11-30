package com.ftracker.mobile.core.transactions

object MerchantNames {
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
