package com.ftracker.mobile.feature.rules.domain

object MerchantRuleMatcher {
    fun matchCategory(merchantName: String?, rules: List<MerchantRuleRow>): String? {
        if (merchantName.isNullOrBlank()) {
            return null
        }
        val haystack: String = merchantName.lowercase()
        for (rule in rules) {
            val needle: String = rule.merchantContains.trim().lowercase()
            if (needle.isNotEmpty() && haystack.contains(needle)) {
                return rule.categoryId
            }
        }
        return null
    }
}
