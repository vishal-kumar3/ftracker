package com.ftracker.mobile.feature.accounts.presentation

data class AccountsUiState(
    val accounts: List<com.ftracker.mobile.feature.accounts.data.local.AccountEntity> = emptyList()
)

sealed interface AccountsEvent {
    data class SaveAccount(
        val accountId: String,
        val displayName: String,
        val creditLimitMinor: Long?,
        val rewardBaseBps: Int?,
        val isArchived: Boolean,
        val isApproved: Boolean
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
        val creditLimitMinor: Long?,
        val rewardBaseBps: Int?
    ) : AccountsEvent

    data class RejectAccount(val accountId: String) : AccountsEvent
}
