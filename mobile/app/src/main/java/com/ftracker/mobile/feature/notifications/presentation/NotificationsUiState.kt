package com.ftracker.mobile.feature.notifications.presentation

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.notifications.domain.InboxListFilter
import com.ftracker.mobile.feature.rules.domain.MerchantRuleMatcher
import com.ftracker.mobile.feature.rules.domain.MerchantRuleRow
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem

data class NotificationsUiState(
    val isListenerEnabled: Boolean = false,
    val isCaptureLikelyAlive: Boolean = true,
    val items: List<TransactionInboxItem> = emptyList(),
    val visibleItems: List<TransactionInboxItem> = emptyList(),
    val reviewQueue: List<TransactionInboxItem> = emptyList(),
    val accounts: List<AccountEntity> = emptyList(),
    val categories: List<LedgerCategory> = emptyList(),
    val isExporting: Boolean = false,
    val isCompactView: Boolean = false,
    val isFilterRowVisible: Boolean = false,
    val filter: InboxListFilter = InboxListFilter(),
    val selectedAlertIds: Set<String> = emptySet(),
    val pendingCategoryByTransactionId: Map<String, String> = emptyMap(),
    val merchantRules: List<MerchantRuleRow> = emptyList()
) {
    val isSelecting: Boolean
        get() = selectedAlertIds.isNotEmpty()
    val currentReviewItem: TransactionInboxItem?
        get() = reviewQueue.firstOrNull()
    val remainingCount: Int
        get() = reviewQueue.size
    val unmatchedCount: Int
        get() = items.count { item -> !item.hasParsedTransaction }

    fun categoryIdFor(item: TransactionInboxItem): String? {
        val transactionId: String = item.transactionId ?: return null
        return pendingCategoryByTransactionId[transactionId]
            ?: item.categoryId
            ?: MerchantRuleMatcher.matchCategory(item.merchantName, merchantRules)
    }
}
