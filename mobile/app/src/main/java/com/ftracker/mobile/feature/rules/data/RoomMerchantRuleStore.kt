package com.ftracker.mobile.feature.rules.data

import com.ftracker.mobile.feature.rules.data.local.MerchantRuleDao
import com.ftracker.mobile.feature.rules.data.local.MerchantRuleEntity
import com.ftracker.mobile.feature.rules.domain.MerchantRuleRow
import com.ftracker.mobile.feature.rules.domain.MerchantRuleStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomMerchantRuleStore(
    private val dao: MerchantRuleDao
) : MerchantRuleStore {
    override suspend fun listRules(): List<MerchantRuleRow> {
        return dao.listAll().map { entity -> mapRow(entity) }
    }

    override fun observeRules(): Flow<List<MerchantRuleRow>> {
        return dao.observeAll().map { entities -> entities.map { entity -> mapRow(entity) } }
    }

    override suspend fun replaceRules(rules: List<MerchantRuleRow>): Unit {
        // ponytail: delete+insert without Room @Transaction; fine for small replace-all sets.
        dao.deleteAll()
        if (rules.isEmpty()) {
            return
        }
        dao.insertAll(
            rules.mapIndexed { index, row ->
                MerchantRuleEntity(
                    id = row.id,
                    merchantContains = row.merchantContains,
                    categoryId = row.categoryId,
                    position = index,
                    updatedAtEpochMs = row.updatedAtEpochMs
                )
            }
        )
    }

    private fun mapRow(entity: MerchantRuleEntity): MerchantRuleRow {
        return MerchantRuleRow(
            id = entity.id,
            merchantContains = entity.merchantContains,
            categoryId = entity.categoryId,
            updatedAtEpochMs = entity.updatedAtEpochMs
        )
    }
}
