package com.ftracker.mobile.feature.home.presentation

import com.ftracker.mobile.R
import com.ftracker.mobile.feature.insights.domain.SpendChoice
import com.ftracker.mobile.feature.transactions.domain.ManualTransactionCreate
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate

sealed interface HomeEvent {
    data object RefreshListenerStatus : HomeEvent
    data object OpenListenerSettings : HomeEvent
    data object OpenInbox : HomeEvent
    data object OpenAccounts : HomeEvent
    data class AddSpend(val create: ManualTransactionCreate) : HomeEvent
    data class EditAndApprove(val update: TransactionCandidateUpdate) : HomeEvent
    data class SetSpendChoice(val choice: SpendChoice) : HomeEvent
    /**
     * Bridge or insight correction: replace a row's tags (the note is kept). Last-write-wins like a Sync edit.
     * With [undo], the confirmation offers Undo, which sends that event (with no further undo).
     */
    data class SetTags(
        val transactionId: String,
        val note: String?,
        val tags: List<String>,
        val messageResId: Int = R.string.home_bridge_saved,
        val undo: SetTags? = null
    ) : HomeEvent
    /** Insight "Change category": same last-write-wins path as a Sync category edit, with an optional Undo. */
    data class SetCategory(
        val transactionId: String,
        val categoryId: String?,
        val messageResId: Int = R.string.home_insight_category_saved,
        val undo: SetCategory? = null
    ) : HomeEvent
    data class LedgerQueryChanged(val query: String) : HomeEvent
    data class DeleteTransaction(val transactionId: String) : HomeEvent
    data class RestoreTransaction(val transactionId: String) : HomeEvent
    data class SetAutoApprove(val isEnabled: Boolean) : HomeEvent
}
