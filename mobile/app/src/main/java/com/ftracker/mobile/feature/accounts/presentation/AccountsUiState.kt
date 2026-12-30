package com.ftracker.mobile.feature.accounts.presentation

import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate
import com.ftracker.mobile.feature.accounts.domain.AccountStatementDay
import com.ftracker.mobile.feature.accounts.domain.AccountListItem
import com.ftracker.mobile.feature.accounts.domain.CombinedRewards
import com.ftracker.mobile.feature.accounts.domain.DueTimelineGroup

data class AccountsUiState(
    val accounts: List<AccountListItem> = emptyList(),
    val dueGroups: List<DueTimelineGroup> = emptyList(),
    /** IST calendar month across live approved credit cards; null with no eligible spend. */
    val combinedRewards: CombinedRewards? = null,
    /** Statement id → amount linked repayments cover. Paid exactly by them: undo says "Mark unpaid". */
    val linkedRepaymentMinorByStatement: Map<String, Long> = emptyMap()
)

sealed interface AccountsEvent {
    data class MergeCard(val source: String, val target: String) : AccountsEvent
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
        val statementDay: Int? = AccountStatementDay.UNCHANGED,
        val colorHex: String? = null,
        val utilizationTargetPercent: Int? = null
    ) : AccountsEvent

    data class CreateAccount(
        val displayName: String,
        val kind: String,
        val bankCode: String,
        val lastDigits: String,
        val creditLimitMinor: Long?,
        val rewardBaseBps: Int?,
        val statementDay: Int? = null,
        val colorHex: String? = null,
        val utilizationTargetPercent: Int? = null
    ) : AccountsEvent

    data class ApproveAccount(
        val accountId: String,
        val displayName: String,
        val lastDigits: String,
        val creditLimitMinor: Long?,
        val rewardBaseBps: Int?,
        /** Null keeps the stored kind. Set when the user picked one while approving a vague "card" account. */
        val kind: String? = null,
        val colorHex: String? = null
    ) : AccountsEvent

    data class RejectAccount(val accountId: String) : AccountsEvent

    data class MarkStatementPaid(val statementId: String) : AccountsEvent

    data class ReopenStatement(val statementId: String) : AccountsEvent
    data class UndoMarkPaid(
        val previous: com.ftracker.mobile.feature.accounts.domain.StatementPaymentUpdate
    ) : AccountsEvent

    /** Null clears the value. */
    data class SetPointValue(val pointValueMilliRupees: Int?) : AccountsEvent
    /** 0 = off; 1..100 otherwise. */
    data class SetUtilizationTarget(val percent: Int) : AccountsEvent
    data class SetOwnAccount(val isOwn: Boolean) : AccountsEvent

    data class AddRewardEntry(
        val kind: String,
        val points: Long,
        val occurredAtEpochMs: Long,
        val note: String?
    ) : AccountsEvent

    data class DeleteRewardEntry(val entryId: String) : AccountsEvent

    data class RestoreRewardEntry(val entryId: String) : AccountsEvent

    data class EditActivityTransaction(val update: TransactionCandidateUpdate) : AccountsEvent

    data class DeleteActivityTransaction(val transactionId: String) : AccountsEvent

    data class RestoreActivityTransaction(val transactionId: String) : AccountsEvent

    data object LoadMoreActivity : AccountsEvent
}

sealed interface AccountsEffect {
    data class MergeConflict(val periodEndEpochMs: Long) : AccountsEffect
    data class ShowMessage(val messageResId: Int) : AccountsEffect
    data class StatementMarkedPaid(
        val previous: com.ftracker.mobile.feature.accounts.domain.StatementPaymentUpdate
    ) : AccountsEffect
    data class RewardEntryDeleted(val entryId: String) : AccountsEffect
    data class ActivityTransactionDeleted(val transactionId: String) : AccountsEffect
}
