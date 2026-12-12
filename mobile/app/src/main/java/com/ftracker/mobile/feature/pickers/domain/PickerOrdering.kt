package com.ftracker.mobile.feature.pickers.domain

object PickerOrdering {
    val byFrequencyThenRecent: Comparator<PickerOption> =
        compareByDescending<PickerOption> { it.usageCount }
            .thenByDescending { it.lastUsedAt ?: Long.MIN_VALUE }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label }

    fun filter(options: List<PickerOption>, query: String): List<PickerOption> {
        val q: String = query.trim().lowercase()
        return if (q.isEmpty()) options else options.filter { option ->
            option.label.lowercase().contains(q) ||
                option.searchKeys.any { key -> key.lowercase().contains(q) }
        }
    }
}
