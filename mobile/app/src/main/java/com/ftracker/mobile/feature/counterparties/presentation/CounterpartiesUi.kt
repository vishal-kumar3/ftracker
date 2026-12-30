package com.ftracker.mobile.feature.counterparties.presentation

data class CounterpartyListItem(
    val id: String,
    val name: String,
    val meta: String,
    val amount: String,
    val searchableText: String,
    /** Spent or refunded this month; listed under the month, the rest under "Other names". */
    val hasActivity: Boolean = true
)

data class UnknownCounterpartyItem(
    val vpa: String,
    val alertCount: Int,
    val searchableText: String
)

data class CounterpartiesUiState(
    val items: List<CounterpartyListItem> = emptyList(),
    val unknownItems: List<UnknownCounterpartyItem> = emptyList(),
    val query: String = "",
    val monthLabel: String = "",
    val totalNames: Int = 0,
    val isEmpty: Boolean = true
)

sealed interface CounterpartiesEvent {
    data object Refresh : CounterpartiesEvent
    data class SetSearch(val value: String) : CounterpartiesEvent
}

data class CounterpartyIdentifierRow(
    val typeLabel: String,
    val value: String,
    val identifierIds: List<String>
)

data class CounterpartySpendRow(
    val dateLabel: String,
    val accountLabel: String,
    val amountLabel: String
)

data class CounterpartyDetailUiState(
    val id: String = "",
    val name: String = "",
    val kindLabel: String = "",
    val categoryLabel: String? = null,
    val categoryId: String? = null,
    val categories: List<com.ftracker.mobile.feature.transactions.domain.LedgerCategory> = emptyList(),
    val identifiers: List<CounterpartyIdentifierRow> = emptyList(),
    val identifierIds: List<String> = emptyList(),
    val identifierChoices: List<String> = emptyList(),
    val monthSummary: String = "",
    val monthTotal: String = "",
    val monthMeta: String = "",
    val spendRows: List<CounterpartySpendRow> = emptyList(),
    /** The global Settings switch; the per-merchant flag only matters while it is on. */
    val isAutoFileOn: Boolean = false,
    val isAutoApproveAllowed: Boolean = true,
    val isMissing: Boolean = false,
    val canEdit: Boolean = false
)

sealed interface CounterpartyDetailEvent {
    data object Refresh : CounterpartyDetailEvent
    data class SetDefaultCategory(val categoryId: String) : CounterpartyDetailEvent
    data class SetAutoApprove(val isEnabled: Boolean) : CounterpartyDetailEvent
    data class LinkVpa(val value: String, val applyToPast: Boolean) : CounterpartyDetailEvent
    data class ForgetIdentifier(val identifierId: String) : CounterpartyDetailEvent
    data class Rename(val name: String) : CounterpartyDetailEvent
    data class UndoRename(val oldName: String) : CounterpartyDetailEvent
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
