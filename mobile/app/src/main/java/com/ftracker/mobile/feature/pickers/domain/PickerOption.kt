package com.ftracker.mobile.feature.pickers.domain

data class PickerOption(
    val id: String?,
    val label: String,
    val subtitle: String?,
    val usageCount: Int,
    val lastUsedAt: Long?,
    val searchKeys: List<String> = emptyList()
)
