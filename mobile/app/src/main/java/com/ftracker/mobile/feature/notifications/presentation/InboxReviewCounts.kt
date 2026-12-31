package com.ftracker.mobile.feature.notifications.presentation

import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem

data class InboxReviewCounts(
    val parsedToCheck: Int,
    val needsTeaching: Int
) {
    companion object {
        fun from(items: List<TransactionInboxItem>): InboxReviewCounts {
            val pending: List<TransactionInboxItem> = items.filter { item -> !item.isReviewed }
            return InboxReviewCounts(
                parsedToCheck = pending.count { item -> item.hasParsedTransaction },
                needsTeaching = pending.count { item -> !item.hasParsedTransaction }
            )
        }
    }
}
