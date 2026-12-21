package com.ftracker.mobile.feature.counterparties.presentation

data class CounterpartyListItem(
    val id: String,
    val name: String,
    val meta: String
)

data class CounterpartiesUiState(
    val items: List<CounterpartyListItem> = emptyList(),
    val isEmpty: Boolean = true
)

sealed interface CounterpartiesEvent {
    data object Refresh : CounterpartiesEvent
}

data class CounterpartyIdentifierRow(
    val typeLabel: String,
    val value: String
)

data class CounterpartyDetailUiState(
    val id: String = "",
    val name: String = "",
    val kindLabel: String = "",
    val categoryLabel: String? = null,
    val identifiers: List<CounterpartyIdentifierRow> = emptyList(),
    val identifierIds: List<String> = emptyList(),
    val identifierChoices: List<String> = emptyList(),
    val monthSummary: String = "",
    val isMissing: Boolean = false,
    val canEdit: Boolean = false
)

sealed interface CounterpartyDetailEvent {
    data object Refresh : CounterpartyDetailEvent
    data class MergeInto(val intoId: String) : CounterpartyDetailEvent
    data class UndoMerge(val undo: com.ftracker.mobile.feature.transactions.data.MergeUndo) : CounterpartyDetailEvent
    data class Split(val identifierIds: List<String>, val newName: String) : CounterpartyDetailEvent
    data class UndoSplit(val undo: com.ftracker.mobile.feature.transactions.data.SplitUndo) : CounterpartyDetailEvent
    data object Forget : CounterpartyDetailEvent
    data class UndoForget(val identifierIds: List<String>) : CounterpartyDetailEvent
}

sealed interface CounterpartyDetailEffect {
    data class ShowUndo(val message: String, val undo: CounterpartyDetailEvent) : CounterpartyDetailEffect
    data class ShowMessage(val messageResId: Int) : CounterpartyDetailEffect
    data class OpenSurvivor(
        val intoId: String,
        val message: String,
        val undo: com.ftracker.mobile.feature.transactions.data.MergeUndo
    ) : CounterpartyDetailEffect
    data object Close : CounterpartyDetailEffect
}
