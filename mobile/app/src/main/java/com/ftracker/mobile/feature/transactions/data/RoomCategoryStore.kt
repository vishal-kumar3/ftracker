package com.ftracker.mobile.feature.transactions.data

import com.ftracker.mobile.feature.transactions.data.local.LedgerCategoryDao
import com.ftracker.mobile.feature.transactions.data.local.LedgerCategoryEntity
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

    override suspend fun create(label: String, nowEpochMs: Long): LedgerCategory {
        val trimmed: String = requireLabel(label)
        val existing: List<LedgerCategoryEntity> = dao.listAll()
        require(existing.size < CategoryStore.MAX_CATEGORIES) {
            "categories must be at most ${CategoryStore.MAX_CATEGORIES}"
        }
        val entity: LedgerCategoryEntity = LedgerCategoryEntity(
            id = CategoryIds.fromLabel(trimmed, existing.map { row -> row.id }.toSet()),
            label = trimmed,
            position = existing.size,
            isBuiltIn = false,
            updatedAtEpochMs = nowEpochMs
        )
        dao.upsert(entity)
        return entity.toDomain()
    }

    override suspend fun rename(id: String, label: String, nowEpochMs: Long): Boolean {
        val trimmed: String = requireLabel(label)
        val existing: LedgerCategoryEntity = dao.listAll().firstOrNull { entity -> entity.id == id }
            ?: return false
        dao.upsert(existing.copy(label = trimmed, updatedAtEpochMs = nowEpochMs))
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

    private fun requireLabel(label: String): String {
        val trimmed: String = label.trim()
        require(trimmed.isNotEmpty() && trimmed.length <= CategoryStore.MAX_LABEL_LENGTH) {
            "label must be 1..${CategoryStore.MAX_LABEL_LENGTH} characters"
        }
        return trimmed
    }

    private fun LedgerCategoryEntity.toDomain(): LedgerCategory {
        return LedgerCategory(
            id = id,
            label = label,
            position = position,
            isBuiltIn = isBuiltIn,
            updatedAtEpochMs = updatedAtEpochMs
        )
    }

    private fun LedgerCategory.toEntity(): LedgerCategoryEntity {
        return LedgerCategoryEntity(
            id = id,
            label = label,
            position = position,
            isBuiltIn = isBuiltIn,
            updatedAtEpochMs = updatedAtEpochMs
        )
    }
}
