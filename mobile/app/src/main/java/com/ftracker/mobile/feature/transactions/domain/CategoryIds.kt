package com.ftracker.mobile.feature.transactions.domain

object CategoryIds {
    private val NON_SLUG: Regex = Regex("[^a-z0-9]+")

    fun fromLabel(label: String, existingIds: Set<String>): String {
        val base: String = label.trim()
            .lowercase()
            .replace(NON_SLUG, "_")
            .trim('_')
            .take(32)
            .ifBlank { "category" }
        if (base !in existingIds) {
            return base
        }
        var suffix: Int = 2
        while ("${base}_$suffix" in existingIds) {
            suffix += 1
        }
        return "${base}_$suffix"
    }
}
