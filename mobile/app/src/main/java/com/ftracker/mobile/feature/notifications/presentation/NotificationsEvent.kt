package com.ftracker.mobile.feature.notifications.presentation

import android.net.Uri
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate

sealed interface NotificationsEvent {
    data object RefreshListenerStatus : NotificationsEvent
    data object OpenListenerSettings : NotificationsEvent
    data class Approve(val transactionId: String) : NotificationsEvent
    data class EditAndApprove(val update: TransactionCandidateUpdate) : NotificationsEvent
    data class Reject(val transactionId: String) : NotificationsEvent
    data class Dismiss(val alertId: String) : NotificationsEvent
    data class Undo(val undo: InboxUndo) : NotificationsEvent
    data object ClearInbox : NotificationsEvent
    data class ExportCsv(
        val uri: Uri,
        val includeUnmatchedAlerts: Boolean
    ) : NotificationsEvent
}
