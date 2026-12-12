package com.ftracker.mobile.feature.accounts.domain

object BankCodes {
    private val codes: Set<String> = setOf(
        "HDFC", "ICICI", "AXIS", "SBI", "SBIN", "KOTAK", "IDFC",
        "YES", "BOB", "PNB", "CANARA", "UNION", "INDUS", "AU", "SLICE"
    )
    fun isKnown(code: String): Boolean = code.trim().uppercase() in codes
}
