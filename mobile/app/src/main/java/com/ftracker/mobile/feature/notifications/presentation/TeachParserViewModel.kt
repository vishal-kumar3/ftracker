package com.ftracker.mobile.feature.notifications.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TeachSpan
import com.ftracker.mobile.core.transactions.TeachToken
import com.ftracker.mobile.core.transactions.TemplateSlot
import com.ftracker.mobile.core.transactions.UserTemplateMatcher
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import com.ftracker.mobile.feature.transactions.domain.UnmatchedTeachAlert
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class TeachParserViewModel(
    application: Application
) : AndroidViewModel(application) {
    private val repository: TransactionInboxRepository =
        (application as FtrackerApplication).transactionInboxRepository
    private val mutableUiState: MutableStateFlow<TeachParserUiState> = MutableStateFlow(TeachParserUiState())
    val uiState: StateFlow<TeachParserUiState> = mutableUiState.asStateFlow()
    private val mutableEffects: MutableSharedFlow<TeachParserEffect> = MutableSharedFlow()
    val effects: SharedFlow<TeachParserEffect> = mutableEffects.asSharedFlow()
    fun load(alertId: String): Unit {
        viewModelScope.launch {
            val alert: UnmatchedTeachAlert? = repository.unmatchedAlertForTeach(alertId)
            if (alert == null) {
                mutableUiState.value = TeachParserUiState(alertId = alertId, isMissing = true)
                return@launch
            }
            mutableUiState.value = TeachParserUiState(
                alertId = alert.alertId,
                sender = alert.sender,
                rawAlert = alert.normalizedText,
                tokens = UserTemplateMatcher.tokenize(alert.normalizedText)
            )
        }
    }
    fun onEvent(event: TeachParserEvent): Unit {
        when (event) {
            is TeachParserEvent.SelectSlot -> selectSlot(event.slot)
            is TeachParserEvent.TapToken -> tapToken(event.token)
            is TeachParserEvent.Clear -> clear(event.slot)
            TeachParserEvent.Save -> save()
            TeachParserEvent.NotTransaction -> notTransaction()
            TeachParserEvent.CopySample -> copySample()
        }
    }
    private fun selectSlot(slot: TemplateSlot): Unit {
        val state: TeachParserUiState = mutableUiState.value
        if (state.selectedSlot == slot) {
            mutableUiState.value = state.copy(
                spans = state.spans.filter { span -> span.slot != slot },
                pendingStart = null
            )
            return
        }
        mutableUiState.value = state.copy(selectedSlot = slot, pendingStart = null)
    }
    private fun tapToken(token: TeachToken): Unit {
        val state: TeachParserUiState = mutableUiState.value
        val slot: TemplateSlot = state.selectedSlot ?: return
        val pendingStart: TeachToken? = state.pendingStart
        if (pendingStart == null) {
            mutableUiState.value = state.copy(pendingStart = token)
            return
        }
        val start: Int = minOf(pendingStart.start, token.start)
        val end: Int = maxOf(pendingStart.end, token.end)
        val withoutSlot: List<TeachSpan> = state.spans.filter { span -> span.slot != slot }
        val overlap: Boolean = withoutSlot.any { span -> start < span.end && end > span.start }
        if (overlap) {
            mutableUiState.value = state.copy(pendingStart = null)
            return
        }
        mutableUiState.value = state.copy(
            spans = withoutSlot + TeachSpan(start = start, end = end, slot = slot),
            pendingStart = null
        )
    }
    private fun clear(slot: TemplateSlot): Unit {
        val state: TeachParserUiState = mutableUiState.value
        mutableUiState.value = state.copy(
            spans = state.spans.filter { span -> span.slot != slot },
            pendingStart = if (state.selectedSlot == slot) null else state.pendingStart
        )
    }
    private fun save(): Unit {
        val state: TeachParserUiState = mutableUiState.value
        if (!state.canSave) {
            viewModelScope.launch {
                mutableEffects.emit(TeachParserEffect.ShowMessage(R.string.teach_need_slots))
            }
            return
        }
        viewModelScope.launch {
            mutableUiState.value = state.copy(isSaving = true)
            val saved: Boolean = repository.teachUnmatchedAlert(state.alertId, state.spans)
            if (saved) {
                mutableEffects.emit(TeachParserEffect.Close)
            } else {
                mutableUiState.value = mutableUiState.value.copy(isSaving = false)
                mutableEffects.emit(TeachParserEffect.ShowMessage(R.string.teach_save_failed))
            }
        }
    }
    private fun notTransaction(): Unit {
        val alertId: String = mutableUiState.value.alertId
        viewModelScope.launch {
            repository.dismiss(alertId)
            mutableEffects.emit(TeachParserEffect.Close)
        }
    }
    private fun copySample(): Unit {
        val state: TeachParserUiState = mutableUiState.value
        val template: String? = UserTemplateMatcher.buildTemplate(state.rawAlert, state.spans)
        if (template == null) {
            viewModelScope.launch {
                mutableEffects.emit(TeachParserEffect.ShowMessage(R.string.teach_need_slots))
            }
            return
        }
        val sample: String? = UserTemplateMatcher.syntheticSample(template, state.sender)
        if (sample == null) {
            viewModelScope.launch {
                mutableEffects.emit(TeachParserEffect.ShowMessage(R.string.teach_sample_refused))
            }
            return
        }
        viewModelScope.launch {
            mutableEffects.emit(TeachParserEffect.CopySample(sample))
        }
    }
}
