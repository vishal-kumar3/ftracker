package com.ftracker.mobile.core.ui.components

internal fun joinContentDescription(parts: List<String?>): String {
    return parts.mapNotNull { part: String? ->
        part?.takeIf { value: String -> value.isNotBlank() }
    }.joinToString(separator = ", ")
}
