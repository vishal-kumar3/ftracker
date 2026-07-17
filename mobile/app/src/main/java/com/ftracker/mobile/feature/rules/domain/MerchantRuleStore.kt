package com.ftracker.mobile.feature.rules.domain

data class MerchantRuleRow(
    val id: String,
    val merchantContains: String,
    val categoryId: String,
    val updatedAtEpochMs: Long
)

interface MerchantRuleStore {
    suspend fun listRules(): List<MerchantRuleRow>
    suspend fun replaceRules(rules: List<MerchantRuleRow>): Unit
}

class InMemoryMerchantRuleStore : MerchantRuleStore {
    private val rows: MutableList<MerchantRuleRow> = mutableListOf()

    override suspend fun listRules(): List<MerchantRuleRow> {
        return rows.toList()
    }

    override suspend fun replaceRules(rules: List<MerchantRuleRow>): Unit {
        rows.clear()
        rows.addAll(rules)
    }
}
