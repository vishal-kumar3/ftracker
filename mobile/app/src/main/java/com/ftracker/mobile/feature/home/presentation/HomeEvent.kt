package com.ftracker.mobile.feature.home.presentation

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
    data class LedgerQueryChanged(val query: String) : HomeEvent
}
