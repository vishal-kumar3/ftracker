package com.ftracker.mobile.feature.notifications.domain

import com.ftracker.mobile.feature.transactions.domain.LedgerCategory

object CategoryLabelMatch {
    fun exact(categories: List<LedgerCategory>, query: String): LedgerCategory? {
        val needle: String = query.trim()
        if (needle.isEmpty()) {
            return null
        }
        return categories.firstOrNull { row -> row.label.equals(needle, ignoreCase = true) }
    }

    fun containing(categories: List<LedgerCategory>, query: String): List<LedgerCategory> {
        val needle: String = query.trim()
        if (needle.isEmpty()) {
            return categories
        }
        return categories.filter { row -> row.label.contains(needle, ignoreCase = true) }
    }
}
