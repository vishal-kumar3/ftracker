package com.ftracker.mobile.feature.rules.domain

object MerchantRuleMatcher {
    fun matchCategory(merchantName: String?, rules: List<MerchantRuleRow>, counterpartyId: String? = null): String? {
        return matchRule(merchantName, rules, counterpartyId)?.categoryId
    }

    fun matchRule(merchantName: String?, rules: List<MerchantRuleRow>, counterpartyId: String? = null): MerchantRuleRow? {
        if (merchantName.isNullOrBlank()) {
            return null
        }
        if (counterpartyId != null) {
            for (rule in rules) {
                if (rule.counterpartyId == counterpartyId) {
                    return rule
                }
            }
        }
        val haystack: String = merchantName.lowercase()
        for (rule in rules) {
            if (rule.counterpartyId != null) continue
            val needle: String = rule.merchantContains.trim().lowercase()
            if (needle.isNotEmpty() && haystack.contains(needle)) {
                return rule
            }
        }
        return null
    }
}
