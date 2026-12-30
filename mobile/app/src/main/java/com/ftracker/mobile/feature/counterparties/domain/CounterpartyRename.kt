package com.ftracker.mobile.feature.counterparties.domain

internal object CounterpartyRename {
    fun trimmedName(name: String): String? {
        val trimmedName: String = name.trim()
        return trimmedName.takeIf { value -> value.isNotEmpty() && value.length <= 60 }
    }
}
