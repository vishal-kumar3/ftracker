package com.ftracker.mobile.feature.transactions.data

import com.ftracker.mobile.feature.transactions.data.local.LedgerCategoryDao
import com.ftracker.mobile.feature.transactions.data.local.LedgerCategoryEntity
import com.ftracker.mobile.feature.transactions.domain.CategoryEmoji
import com.ftracker.mobile.feature.transactions.domain.CategoryIds
import com.ftracker.mobile.feature.transactions.domain.CategoryStore
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomCategoryStore(
    private val dao: LedgerCategoryDao
) : CategoryStore {
    override fun observeCategories(): Flow<List<LedgerCategory>> {
        return dao.observeAll().map { entities -> entities.map { entity -> entity.toDomain() } }
    }

    override suspend fun listCategories(): List<LedgerCategory> {
        return dao.listAll().map { entity -> entity.toDomain() }
    }

    override suspend fun create(label: String, emoji: String?, nowEpochMs: Long): LedgerCategory {
        val trimmed: String = CategoryStore.requireLabel(label)
        val glyph: String? = CategoryEmoji.normalize(emoji, isBuiltIn = false)
        val existing: List<LedgerCategoryEntity> = dao.listAll()
        require(existing.size < CategoryStore.MAX_CATEGORIES) {
            "categories must be at most ${CategoryStore.MAX_CATEGORIES}"
        }
        val entity: LedgerCategoryEntity = LedgerCategoryEntity(
            id = CategoryIds.fromLabel(trimmed, existing.map { row -> row.id }.toSet()),
            label = trimmed,
            position = existing.size,
            isBuiltIn = false,
            updatedAtEpochMs = nowEpochMs,
            emoji = glyph
        )
        dao.upsert(entity)
        return entity.toDomain()
    }

    override suspend fun update(id: String, label: String, emoji: String?, nowEpochMs: Long): Boolean {
        val trimmed: String = CategoryStore.requireLabel(label)
        val existing: LedgerCategoryEntity = dao.listAll().firstOrNull { entity -> entity.id == id }
            ?: return false
        val glyph: String? = if (existing.isBuiltIn) null else CategoryEmoji.normalize(emoji, isBuiltIn = false)
        dao.upsert(existing.copy(label = trimmed, emoji = glyph, updatedAtEpochMs = nowEpochMs))
        return true
    }

    override suspend fun delete(id: String): Boolean {
        return dao.deleteById(id) > 0
    }

    override suspend fun replaceAll(categories: List<LedgerCategory>): Unit {
        // ponytail: delete+insert without Room @Transaction; fine for small replace-all sets.
        dao.deleteAll()
        if (categories.isEmpty()) {
            return
        }
        dao.insertAll(categories.map { row -> row.toEntity() })
    }

    private fun LedgerCategoryEntity.toDomain(): LedgerCategory {
        return LedgerCategory(
            id = id,
            label = label,
            position = position,
            isBuiltIn = isBuiltIn,
            updatedAtEpochMs = updatedAtEpochMs,
            emoji = emoji
        )
    }

    private fun LedgerCategory.toEntity(): LedgerCategoryEntity {
        return LedgerCategoryEntity(
            id = id,
            label = label,
            position = position,
            isBuiltIn = isBuiltIn,
            updatedAtEpochMs = updatedAtEpochMs,
            emoji = emoji
        )
    }
}
