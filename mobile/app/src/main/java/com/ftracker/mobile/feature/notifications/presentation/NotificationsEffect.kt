package com.ftracker.mobile.feature.notifications.presentation

import android.content.Intent
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate

sealed interface InboxUndo {
    data class Approve(val transactionIds: List<String>) : InboxUndo
    data class Reject(val transactionId: String) : InboxUndo
    data class RejectMany(val transactionIds: List<String>) : InboxUndo
    data class Dismiss(val alertId: String) : InboxUndo
    data class NotDuplicate(val transactionId: String, val duplicateOfId: String) : InboxUndo
}

sealed interface NotificationsEffect {
    data class OpenIntent(val intent: Intent) : NotificationsEffect
    data class PromptCreditLimit(
        val accountId: String,
        val cardLabel: String,
        val transactionId: String,
        val categoryId: String?,
        val edit: TransactionCandidateUpdate? = null
    ) : NotificationsEffect
    data object CreditLimitSaved : NotificationsEffect
    data class CreditLimitFailed(
        @StringRes val messageResId: Int
    ) : NotificationsEffect
    data class ShowMessage(@StringRes val messageResId: Int) : NotificationsEffect
    data class ShowQuantityMessage(
        @PluralsRes val messageResId: Int,
        val quantity: Int
    ) : NotificationsEffect
    data class ShowImportCsvResult(
        val inserted: Int,
        val skipped: Int
    ) : NotificationsEffect
    data class OfferUndo(
        @StringRes val messageResId: Int,
        val undo: InboxUndo,
        val message: String? = null
    ) : NotificationsEffect
    data class OfferApplyToSimilar(
        val counterpartyId: String,
        val count: Int
    ) : NotificationsEffect
}
