package com.ftracker.mobile.feature.notifications.presentation

import com.ftracker.mobile.core.transactions.TeachSpan
import com.ftracker.mobile.core.transactions.TeachToken
import com.ftracker.mobile.core.transactions.TemplateSlot

data class TeachParserUiState(
    val alertId: String = "",
    val sender: String = "",
    val rawAlert: String = "",
    val tokens: List<TeachToken> = emptyList(),
    val spans: List<TeachSpan> = emptyList(),
    val selectedSlot: TemplateSlot? = null,
    val pendingStart: TeachToken? = null,
    val isMissing: Boolean = false,
    val isSaving: Boolean = false
) {
    fun valueFor(slot: TemplateSlot): String? {
        val span: TeachSpan = spans.firstOrNull { item -> item.slot == slot } ?: return null
        return rawAlert.substring(span.start, span.end)
    }
    val canSave: Boolean
        get() = !isMissing && !isSaving &&
            spans.any { span -> span.slot == TemplateSlot.AMOUNT } &&
            spans.any { span -> span.slot == TemplateSlot.DIRECTION }
}

sealed interface TeachParserEvent {
    data class SelectSlot(val slot: TemplateSlot) : TeachParserEvent
    data class TapToken(val token: TeachToken) : TeachParserEvent
    data class Clear(val slot: TemplateSlot) : TeachParserEvent
    data object Save : TeachParserEvent
    data object NotTransaction : TeachParserEvent
    data object CopySample : TeachParserEvent
}

sealed interface TeachParserEffect {
    data object Close : TeachParserEffect
    data class CopySample(val sample: String) : TeachParserEffect
    data class ShowMessage(val messageResId: Int) : TeachParserEffect
}
