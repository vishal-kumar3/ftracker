package com.ftracker.mobile.feature.notifications.domain

import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem

object InboxVisibleItems {
    fun from(items: List<TransactionInboxItem>): List<TransactionInboxItem> {
        return items.filter { item -> !item.isReviewed }
    }
}
