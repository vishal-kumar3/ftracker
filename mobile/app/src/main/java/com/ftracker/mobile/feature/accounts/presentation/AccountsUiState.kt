package com.ftracker.mobile.feature.accounts.presentation

import com.ftracker.mobile.feature.accounts.domain.AccountStatementDay
import com.ftracker.mobile.feature.accounts.domain.AccountListItem
import com.ftracker.mobile.feature.accounts.domain.DueTimelineGroup

data class AccountsUiState(
    val accounts: List<AccountListItem> = emptyList(),
    val dueGroups: List<DueTimelineGroup> = emptyList()
)

sealed interface AccountsEvent {
    data class SaveAccount(
        val accountId: String,
        val displayName: String,
        val kind: String,
        val bankCode: String,
        val lastDigits: String,
        val creditLimitMinor: Long?,
        val rewardBaseBps: Int?,
        val isArchived: Boolean,
        val isApproved: Boolean,
        val statementDay: Int? = AccountStatementDay.UNCHANGED
    ) : AccountsEvent

    data class CreateAccount(
        val displayName: String,
        val kind: String,
        val bankCode: String,
        val lastDigits: String,
        val creditLimitMinor: Long?,
        val rewardBaseBps: Int?
    ) : AccountsEvent

    data class ApproveAccount(
        val accountId: String,
        val displayName: String,
        val lastDigits: String,
        val creditLimitMinor: Long?,
        val rewardBaseBps: Int?
    ) : AccountsEvent

    data class RejectAccount(val accountId: String) : AccountsEvent

    data class MarkStatementPaid(val statementId: String) : AccountsEvent

    data class ReopenStatement(val statementId: String) : AccountsEvent
}

sealed interface AccountsEffect {
    data class ShowMessage(val messageResId: Int) : AccountsEffect
    data class StatementMarkedPaid(val statementId: String) : AccountsEffect
}
