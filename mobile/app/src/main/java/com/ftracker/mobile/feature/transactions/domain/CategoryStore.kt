package com.ftracker.mobile.feature.transactions.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.BreakIterator

data class LedgerCategory(
    val id: String,
    val label: String,
    val position: Int,
    val isBuiltIn: Boolean,
    val updatedAtEpochMs: Long,
    val emoji: String? = null
) {
    val displayLabel: String
        get() = emoji?.let { glyph: String -> "$glyph $label" } ?: label
}

object CategoryEmoji {
    const val MAX_LENGTH: Int = 16

    // Android backs java.text.BreakIterator with ICU, so ZWJ and skin-tone sequences count as one grapheme.
    fun normalize(raw: String?, isBuiltIn: Boolean): String? {
        val trimmed: String = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return null
        }
        require(!isBuiltIn) { "built-in categories cannot have an emoji" }
        require(trimmed.length <= MAX_LENGTH && graphemeCount(trimmed) == 1) {
            "emoji must be one character"
        }
        return trimmed
    }

    private fun graphemeCount(value: String): Int {
        val iterator: BreakIterator = BreakIterator.getCharacterInstance()
        iterator.setText(value)
        var count: Int = 0
        while (iterator.next() != BreakIterator.DONE) {
            count++
        }
        return count
    }
}

interface CategoryStore {
    fun observeCategories(): Flow<List<LedgerCategory>>
    suspend fun listCategories(): List<LedgerCategory>
    suspend fun create(label: String, emoji: String?, nowEpochMs: Long): LedgerCategory
    suspend fun update(id: String, label: String, emoji: String?, nowEpochMs: Long): Boolean
    suspend fun delete(id: String): Boolean
    suspend fun replaceAll(categories: List<LedgerCategory>): Unit

    companion object {
        const val MAX_CATEGORIES: Int = 64
        const val MAX_LABEL_LENGTH: Int = 64

        fun requireLabel(label: String): String {
            val trimmed: String = label.trim()
            require(trimmed.isNotEmpty() && trimmed.length <= MAX_LABEL_LENGTH) {
                "label must be 1..$MAX_LABEL_LENGTH characters"
            }
            return trimmed
        }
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

    override suspend fun create(label: String, emoji: String?, nowEpochMs: Long): LedgerCategory {
        val trimmed: String = CategoryStore.requireLabel(label)
        val glyph: String? = CategoryEmoji.normalize(emoji, isBuiltIn = false)
        require(rows.size < CategoryStore.MAX_CATEGORIES) {
            "categories must be at most ${CategoryStore.MAX_CATEGORIES}"
        }
        val id: String = CategoryIds.fromLabel(trimmed, rows.map { row -> row.id }.toSet())
        val row: LedgerCategory = LedgerCategory(
            id = id,
            label = trimmed,
            position = rows.size,
            isBuiltIn = false,
            updatedAtEpochMs = nowEpochMs,
            emoji = glyph
        )
        rows.add(row)
        publish()
        return row
    }

    override suspend fun update(id: String, label: String, emoji: String?, nowEpochMs: Long): Boolean {
        val trimmed: String = CategoryStore.requireLabel(label)
        val index: Int = rows.indexOfFirst { row -> row.id == id }
        if (index < 0) {
            return false
        }
        val glyph: String? = if (rows[index].isBuiltIn) null else CategoryEmoji.normalize(emoji, isBuiltIn = false)
        rows[index] = rows[index].copy(label = trimmed, emoji = glyph, updatedAtEpochMs = nowEpochMs)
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
}
