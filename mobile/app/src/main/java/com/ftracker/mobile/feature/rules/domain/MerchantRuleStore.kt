package com.ftracker.mobile.feature.rules.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MerchantRuleRow(
    val id: String,
    val merchantContains: String,
    val categoryId: String,
    val updatedAtEpochMs: Long,
    val counterpartyId: String? = null
)

interface MerchantRuleStore {
    suspend fun listRules(): List<MerchantRuleRow>
    fun observeRules(): Flow<List<MerchantRuleRow>>
    suspend fun replaceRules(rules: List<MerchantRuleRow>): Unit
    suspend fun addForCounterparty(counterpartyId: String, name: String, categoryId: String): Unit =
        Unit
}

class InMemoryMerchantRuleStore : MerchantRuleStore {
    private val rows: MutableList<MerchantRuleRow> = mutableListOf()
    private val mutableRows: MutableStateFlow<List<MerchantRuleRow>> =
        MutableStateFlow(emptyList())

    override suspend fun listRules(): List<MerchantRuleRow> {
        return rows.toList()
    }

    override fun observeRules(): Flow<List<MerchantRuleRow>> {
        return mutableRows.asStateFlow()
    }

    override suspend fun replaceRules(rules: List<MerchantRuleRow>): Unit {
        rows.clear()
        rows.addAll(rules)
        mutableRows.value = rows.toList()
    }
}
