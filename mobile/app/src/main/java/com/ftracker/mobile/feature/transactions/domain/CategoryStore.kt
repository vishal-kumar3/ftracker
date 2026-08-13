package com.ftracker.mobile.feature.transactions.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LedgerCategory(
    val id: String,
    val label: String,
    val position: Int,
    val isBuiltIn: Boolean,
    val updatedAtEpochMs: Long
)

interface CategoryStore {
    fun observeCategories(): Flow<List<LedgerCategory>>
    suspend fun listCategories(): List<LedgerCategory>
    suspend fun create(label: String, nowEpochMs: Long): LedgerCategory
    suspend fun rename(id: String, label: String, nowEpochMs: Long): Boolean
    suspend fun delete(id: String): Boolean
    suspend fun replaceAll(categories: List<LedgerCategory>): Unit

    companion object {
        const val MAX_CATEGORIES: Int = 64
        const val MAX_LABEL_LENGTH: Int = 64
    }
}

class InMemoryCategoryStore : CategoryStore {
    private val rows: MutableList<LedgerCategory> = mutableListOf()
    private val mutableRows: MutableStateFlow<List<LedgerCategory>> =
        MutableStateFlow(emptyList())

    override fun observeCategories(): Flow<List<LedgerCategory>> {
        return mutableRows.asStateFlow()
    }

    override suspend fun listCategories(): List<LedgerCategory> {
        return rows.toList()
    }

    override suspend fun create(label: String, nowEpochMs: Long): LedgerCategory {
        val trimmed: String = requireLabel(label)
        require(rows.size < CategoryStore.MAX_CATEGORIES) {
            "categories must be at most ${CategoryStore.MAX_CATEGORIES}"
        }
        val id: String = CategoryIds.fromLabel(trimmed, rows.map { row -> row.id }.toSet())
        val row: LedgerCategory = LedgerCategory(
            id = id,
            label = trimmed,
            position = rows.size,
            isBuiltIn = false,
            updatedAtEpochMs = nowEpochMs
        )
        rows.add(row)
        publish()
        return row
    }

    override suspend fun rename(id: String, label: String, nowEpochMs: Long): Boolean {
        val trimmed: String = requireLabel(label)
        val index: Int = rows.indexOfFirst { row -> row.id == id }
        if (index < 0) {
            return false
        }
        rows[index] = rows[index].copy(label = trimmed, updatedAtEpochMs = nowEpochMs)
        publish()
        return true
    }

    override suspend fun delete(id: String): Boolean {
        val removed: Boolean = rows.removeAll { row -> row.id == id }
        if (removed) {
            publish()
        }
        return removed
    }

    override suspend fun replaceAll(categories: List<LedgerCategory>): Unit {
        rows.clear()
        rows.addAll(categories)
        publish()
    }

    private fun publish(): Unit {
        mutableRows.value = rows.toList()
    }

    private fun requireLabel(label: String): String {
        val trimmed: String = label.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= CategoryStore.MAX_LABEL_LENGTH) {
            "label must be 1..${CategoryStore.MAX_LABEL_LENGTH} characters"
        }
        return trimmed
    }
}
