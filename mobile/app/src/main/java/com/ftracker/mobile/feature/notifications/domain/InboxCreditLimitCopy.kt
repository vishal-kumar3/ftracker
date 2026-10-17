package com.ftracker.mobile.feature.notifications.domain

object InboxCreditLimitCopy {
    fun cardLabel(displayName: String?, lastDigits: String?): String? {
        val name: String? = displayName?.trim()?.takeIf { value -> value.isNotEmpty() }
        if (name != null) {
            return name
        }
        val digits: String = lastDigits?.trim()?.takeIf { value -> value.isNotEmpty() } ?: return null
        return "••••$digits"
    }
}
