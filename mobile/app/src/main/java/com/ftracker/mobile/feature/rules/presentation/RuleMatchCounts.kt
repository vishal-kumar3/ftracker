package com.ftracker.mobile.feature.rules.presentation

import com.ftracker.mobile.feature.rules.domain.MerchantRuleMatcher
import com.ftracker.mobile.feature.rules.domain.MerchantRuleRow
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem

object RuleMatchCounts {
    fun waitingInbox(
        rule: MerchantRuleRow,
        rules: List<MerchantRuleRow>,
        inboxItems: List<TransactionInboxItem>
    ): Int {
        return inboxItems.count { item ->
            !item.isReviewed &&
                MerchantRuleMatcher.matchRule(item.merchantName, rules, item.counterpartyId)?.id == rule.id
        }
    }
}
