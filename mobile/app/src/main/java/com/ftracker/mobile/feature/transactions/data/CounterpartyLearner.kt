package com.ftracker.mobile.feature.transactions.data

import com.ftracker.mobile.core.transactions.CounterpartyIdentifiers
import com.ftracker.mobile.core.transactions.IdentifierKey
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyDao
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyIdentifierEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionInboxDao
import java.util.UUID

class CounterpartyLearner(
    private val dao: CounterpartyDao,
    private val transactionDao: TransactionInboxDao
) {
    suspend fun resolve(keys: List<IdentifierKey>): CounterpartyEntity? {
        for (key in keys) {
            dao.findByIdentifier(key.idType, key.value)?.let { return it }
        }
        return null
    }
    suspend fun learn(transactionId: String, merchantName: String, userCategoryId: String?, keys: List<IdentifierKey>, nowEpochMs: Long): String {
        val counterparty: CounterpartyEntity = resolve(keys) ?: CounterpartyEntity(
            id = UUID.randomUUID().toString(),
            kind = "MERCHANT",
            displayName = merchantName,
            defaultCategoryId = null,
            ownAccountId = null,
            createdAtEpochMs = nowEpochMs,
            updatedAtEpochMs = nowEpochMs,
            deletedAtEpochMs = null
        ).also { dao.insertCounterparty(it) }
        for (key in keys) {
            dao.insertIdentifier(
                CounterpartyIdentifierEntity(
                    id = UUID.randomUUID().toString(),
                    counterpartyId = counterparty.id,
                    idType = key.idType,
                    normalizedValue = key.value,
                    source = "USER",
                    confidence = 1.0,
                    lastSeenAtEpochMs = nowEpochMs,
                    createdAtEpochMs = nowEpochMs,
                    updatedAtEpochMs = nowEpochMs,
                    deletedAtEpochMs = null
                )
            )
        }
        if (userCategoryId != null && userCategoryId != counterparty.defaultCategoryId) {
            dao.setDefaultCategory(counterparty.id, userCategoryId, nowEpochMs)
        }
        transactionDao.setCounterparty(transactionId, counterparty.id, nowEpochMs)
        return counterparty.id
    }
    suspend fun similar(counterpartyId: String): List<TransactionEntity> {
        val aliases: Set<String> = dao.listIdentifiers(counterpartyId)
            .filter { it.idType == CounterpartyIdentifiers.NAME_ALIAS }.map { it.normalizedValue }.toSet()
        return transactionDao.listUnlinkedNamed().filter { CounterpartyIdentifiers.normalizeName(it.merchantName) in aliases }
    }
    suspend fun applyToSimilar(counterpartyId: String, nowEpochMs: Long): Int {
        val categoryId: String? = dao.findCounterparty(counterpartyId)?.defaultCategoryId
        return similar(counterpartyId).map { it.id }.chunked(500)
            .sumOf { ids -> transactionDao.linkSimilar(ids, counterpartyId, categoryId, nowEpochMs) }
    }
}
