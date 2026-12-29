package com.ftracker.mobile.feature.notifications.presentation

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.notifications.domain.InboxListFilter
import com.ftracker.mobile.feature.rules.domain.MerchantRuleMatcher
import com.ftracker.mobile.feature.rules.domain.MerchantRuleRow
import com.ftracker.mobile.feature.transactions.domain.CategoryUsage
import com.ftracker.mobile.feature.transactions.domain.CategoryUsageRanking
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetRow

data class NotificationsUiState(
    val isListenerEnabled: Boolean = false,
    val isCaptureLikelyAlive: Boolean = true,
    val items: List<TransactionInboxItem> = emptyList(),
    val visibleItems: List<TransactionInboxItem> = emptyList(),
    val reviewQueue: List<TransactionInboxItem> = emptyList(),
    val accounts: List<AccountEntity> = emptyList(),
    val categories: List<LedgerCategory> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val categoryBudgets: List<CategoryBudgetRow> = emptyList(),
    val isExporting: Boolean = false,
    val isImporting: Boolean = false,
    val isCompactView: Boolean = false,
    val filter: InboxListFilter = InboxListFilter(),
    val selectedAlertIds: Set<String> = emptySet(),
    val pendingCategoryByTransactionId: Map<String, String> = emptyMap(),
    val confirmedMerchantTransactionIds: Set<String> = emptySet(),
    val merchantRules: List<MerchantRuleRow> = emptyList(),
    val categoryUsage: List<CategoryUsage> = emptyList()
) {
    val rankedCategories: List<LedgerCategory>
        get() = CategoryUsageRanking.rank(categories, categoryUsage)
    val isSelecting: Boolean
        get() = selectedAlertIds.isNotEmpty()
    val currentReviewItem: TransactionInboxItem?
        get() = reviewQueue.firstOrNull()
    /** Parsed cards in the review queue, including the one on screen. Drives Filed n/total and the card stack. */
    val remainingCount: Int
        get() = reviewQueue.size

    /** "N left": parsed cards still waiting after the one on screen. */
    val cardsAfterCurrentCount: Int
        get() = (reviewQueue.size - 1).coerceAtLeast(0)
    val unmatchedCount: Int
        get() = items.count { item -> !item.hasParsedTransaction }

    fun categoryIdFor(item: TransactionInboxItem): String? {
        val transactionId: String = item.transactionId ?: return null
        return pendingCategoryByTransactionId[transactionId] ?: suggestedCategoryIdFor(item)
    }

    /** Parser category, else a merchant rule. Ignores the pending pick, so a tap never moves the pinned key. */
    fun suggestedCategoryIdFor(item: TransactionInboxItem): String? {
        return item.categoryId ?: MerchantRuleMatcher.matchCategory(item.merchantName, merchantRules)
    }
}
