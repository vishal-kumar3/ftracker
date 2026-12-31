package com.ftracker.mobile.feature.transactions.domain

import com.ftracker.mobile.core.transactions.TeachSpan
import kotlinx.coroutines.flow.first

/** Multi-step Inbox actions shared by the phone screens and Sync Mode. */

enum class LimitApproval {
    FILED,
    LIMIT_REJECTED,
    NOT_FILED
}

/**
 * Saves the card limit an approval was waiting on, then files the row. A plain approve of a flagged
 * possible duplicate clears the flag first and puts it back if filing fails.
 */
suspend fun TransactionInboxRepository.saveLimitAndFile(
    accountId: String,
    transactionId: String,
    limitMinor: Long,
    categoryId: String?,
    edit: TransactionCandidateUpdate?,
    isPossibleDuplicate: Boolean
): LimitApproval {
    if (!setCreditLimit(accountId, limitMinor)) {
        return LimitApproval.LIMIT_REJECTED
    }
    val duplicateOfId: String? = if (edit == null && isPossibleDuplicate) markNotDuplicate(transactionId) else null
    val approved: Boolean = if (edit != null) editAndApprove(edit) else approve(transactionId, categoryId)
    if (approved) {
        return LimitApproval.FILED
    }
    duplicateOfId?.let { twinId: String -> restorePossibleDuplicate(transactionId, twinId) }
    return LimitApproval.NOT_FILED
}

sealed interface TeachOutcome {
    data object Failed : TeachOutcome

    /** Taught; nothing left to approve (already filed, or flagged so the user decides). */
    data class Saved(val transactionId: String?) : TeachOutcome
    data class ReadyToApprove(val transactionId: String) : TeachOutcome
}

suspend fun TransactionInboxRepository.teachAndFindFiled(alertId: String, spans: List<TeachSpan>): TeachOutcome {
    if (!teachUnmatchedAlert(alertId, spans)) {
        return TeachOutcome.Failed
    }
    val filed: TransactionInboxItem? = observeInbox().first()
        .firstOrNull { item -> item.alertId == alertId && item.transactionId != null }
    val transactionId: String? = filed?.transactionId
    // A possible duplicate stays in the queue so the user decides; an auto-approved row is already filed.
    return if (transactionId != null && !filed.isReviewed && !filed.isPossibleDuplicate) {
        TeachOutcome.ReadyToApprove(transactionId)
    } else {
        TeachOutcome.Saved(transactionId)
    }
}
