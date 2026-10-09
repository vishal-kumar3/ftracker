package com.ftracker.mobile.feature.accounts.domain

object AccountApproval {
    fun canApprove(kind: String, creditLimitMinor: Long?): Boolean {
        return kind != "CREDIT_CARD" || (creditLimitMinor != null && creditLimitMinor > 0L)
    }
}
