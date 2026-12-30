package com.ftracker.mobile.feature.notifications.presentation

import com.ftracker.mobile.feature.transactions.domain.CsvExportOptions
import com.ftracker.mobile.feature.transactions.domain.ExportPrivacy
import android.net.Uri
import com.ftracker.mobile.feature.notifications.domain.InboxDateFilter
import com.ftracker.mobile.feature.notifications.domain.InboxParseStatus
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate

sealed interface NotificationsEvent {
    data object RefreshListenerStatus : NotificationsEvent
    data object OpenListenerSettings : NotificationsEvent
    data class Approve(val transactionId: String, val categoryId: String? = null) : NotificationsEvent
    /** An alert the parser missed: learn the format from the marked words, then approve the row. */
    data class TeachAndApprove(val alertId: String, val spans: List<com.ftracker.mobile.core.transactions.TeachSpan>) :
        NotificationsEvent
    data class SaveLimitAndApprove(
        val accountId: String,
        val limitMinor: Long,
        val transactionId: String,
        val categoryId: String?,
        val edit: TransactionCandidateUpdate? = null
    ) : NotificationsEvent
    data object CancelCreditLimit : NotificationsEvent
    data class ApproveMany(val transactionIds: List<String>) : NotificationsEvent
    data class EditAndApprove(val update: TransactionCandidateUpdate) : NotificationsEvent
    data class AssignAccount(val transactionId: String, val accountId: String, val rememberAlias: Boolean) : NotificationsEvent
    data class ApplyToSimilar(val counterpartyId: String) : NotificationsEvent
    data class Reject(val transactionId: String) : NotificationsEvent
    data class RejectMany(val transactionIds: List<String>) : NotificationsEvent
    data class Dismiss(val alertId: String) : NotificationsEvent
    /** Possible duplicate: it is a separate spend; clear the flag and keep it in the Inbox to file. */
    data class NotDuplicate(val transactionId: String) : NotificationsEvent
    /** Possible duplicate: it is the same as the flagged twin; soft-delete this one (Undo restores it). */
    data class SameAsDuplicate(val transactionId: String) : NotificationsEvent
    data class Undo(val undo: InboxUndo) : NotificationsEvent
    data object ClearInbox : NotificationsEvent
    data object ReparseUnmatched : NotificationsEvent
    data class ExportCsv(
        val uri: Uri,
        val options: CsvExportOptions
    ) : NotificationsEvent
    data class ExportCardStatementsCsv(val uri: Uri, val privacy: ExportPrivacy) : NotificationsEvent
    data class ImportCsv(val uri: Uri) : NotificationsEvent
    data object ToggleCompactView : NotificationsEvent
    data class SetParseStatus(val status: InboxParseStatus) : NotificationsEvent
    data class SetAccountFilter(val accountId: String?) : NotificationsEvent
    data class SetDateFilter(val date: InboxDateFilter) : NotificationsEvent
    data object ClearFilters : NotificationsEvent
    data class SelectCategory(val transactionId: String, val categoryId: String?) : NotificationsEvent
    data class ConfirmMerchant(val transactionId: String) : NotificationsEvent
    data class ToggleSelection(val alertId: String) : NotificationsEvent
    data object SelectAllVisible : NotificationsEvent
    data object ClearSelection : NotificationsEvent
    data object SnapshotCategoryUsage : NotificationsEvent
    data class CreateCategory(val label: String, val emoji: String?, val isEmojiPicked: Boolean) : NotificationsEvent
    data class UpdateCategory(val id: String, val label: String, val emoji: String?) : NotificationsEvent
    data class DeleteCategory(val id: String) : NotificationsEvent
}
