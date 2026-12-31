package com.ftracker.mobile.feature.counterparties.data

import androidx.room.withTransaction
import com.ftracker.mobile.core.transactions.CounterpartyIdentifiers
import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyRepository
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyRename
import com.ftracker.mobile.feature.transactions.data.CounterpartyLearner
import com.ftracker.mobile.feature.transactions.data.MergeUndo
import com.ftracker.mobile.feature.transactions.data.SplitUndo
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyDao
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyIdentifierEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionInboxDao
import java.time.Clock
import java.util.UUID

class RoomCounterpartyRepository(
    private val database: FtrackerDatabase,
    private val dao: CounterpartyDao = database.counterpartyDao(),
    private val transactionDao: TransactionInboxDao = database.transactionInboxDao(),
    private val clock: Clock = Clock.systemUTC(),
    private val learner: CounterpartyLearner = CounterpartyLearner(dao, transactionDao, database)
) : CounterpartyRepository {
    override suspend fun listLive(): List<CounterpartyEntity> =
        dao.listLive().filter { row -> row.kind != "OWN_ACCOUNT" }
    override suspend fun find(id: String): CounterpartyEntity? = dao.findCounterparty(id)
    override suspend fun findAnyState(id: String): CounterpartyEntity? = dao.findCounterpartyAnyState(id)
    override suspend fun listIdentifiers(counterpartyId: String): List<CounterpartyIdentifierEntity> =
        dao.listIdentifiers(counterpartyId)
    override suspend fun listTransactions(counterpartyId: String): List<TransactionEntity> =
        transactionDao.listByCounterparty(counterpartyId)
    override suspend fun listLinkedTransactions(startEpochMs: Long, endEpochMs: Long): List<TransactionEntity> =
        transactionDao.listLinkedBetween(startEpochMs, endEpochMs)
    override suspend fun listAllIdentifiers(): List<CounterpartyIdentifierEntity> =
        dao.listLiveIdentifiers()
    override suspend fun merge(fromId: String, intoId: String): MergeUndo? =
        learner.merge(fromId, intoId, clock.millis())
    override suspend fun undoMerge(undo: MergeUndo): Boolean {
        learner.undoMerge(undo, clock.millis())
        return true
    }
    override suspend fun forgetIdentifier(identifierId: String): Int =
        learner.forget(identifierId, clock.millis())
    override suspend fun restoreIdentifier(identifierId: String): Boolean =
        learner.restoreIdentifier(identifierId, clock.millis())
    override suspend fun split(
        counterpartyId: String,
        identifierIds: List<String>,
        newName: String
    ): String? = learner.split(counterpartyId, identifierIds, newName, clock.millis())
    override suspend fun undoSplit(undo: SplitUndo): Boolean =
        learner.undoSplit(undo, clock.millis())
    override suspend fun linkVpa(counterpartyId: String, vpa: String, applyToPast: Boolean): Int =
        learner.linkVpa(counterpartyId, vpa, clock.millis(), applyToPast)
    override suspend fun countPastByVpa(vpa: String): Int {
        val normalized: String = com.ftracker.mobile.core.transactions.CounterpartyIdentifiers.canonicalVpa(vpa)
        if (normalized.isEmpty()) {
            return 0
        }
        return transactionDao.listByVpa(normalized).size
    }
    override suspend fun seenAsName(vpa: String): String? {
        val canonical: String =
            com.ftracker.mobile.core.transactions.CounterpartyIdentifiers.canonicalVpa(vpa)
        val names: List<String> = transactionDao.listByVpa(canonical)
            .mapNotNull { row -> row.merchantName?.trim()?.takeIf { name -> name.isNotEmpty() } }
            .filter { name ->
                !com.ftracker.mobile.core.transactions.CounterpartyIdentifiers.looksLikeVpaMerchant(
                    name,
                    canonical
                )
            }
            .distinct()
        return names.singleOrNull() ?: names.firstOrNull()
    }
    override suspend fun create(displayName: String, kind: String): String? =
        learner.createNamed(displayName, kind, clock.millis())
    override suspend fun setAutoApproveAllowed(id: String, isAllowed: Boolean): Unit {
        dao.setAutoApproveAllowed(id, isAllowed, clock.millis())
    }
    override suspend fun rename(id: String, name: String): Boolean {
        val displayName: String = CounterpartyRename.trimmedName(name) ?: return false
        return renameTo(id, displayName)
    }
    override suspend fun undoRename(id: String, name: String): Boolean {
        val displayName: String = name.trim()
        if (displayName.isEmpty()) {
            return false
        }
        return renameTo(id, displayName)
    }
    private suspend fun renameTo(id: String, displayName: String): Boolean {
        return database.withTransaction {
            val counterparty: CounterpartyEntity = dao.findCounterparty(id) ?: return@withTransaction false
            if (counterparty.kind == "OWN_ACCOUNT") {
                return@withTransaction false
            }
            if (counterparty.displayName == displayName) {
                return@withTransaction true
            }
            val now: Long = clock.millis()
            val aliasValue: String = CounterpartyIdentifiers.normalizeName(counterparty.displayName)
            if (aliasValue.isNotEmpty()) {
                val alias: CounterpartyIdentifierEntity? =
                    dao.findIdentifierAnyState(CounterpartyIdentifiers.NAME_ALIAS, aliasValue)
                if (alias != null) {
                    dao.restoreAndRepointIdentifier(alias.id, counterparty.id, "USER", now)
                } else {
                    dao.insertIdentifier(
                        CounterpartyIdentifierEntity(
                            id = UUID.randomUUID().toString(),
                            counterpartyId = counterparty.id,
                            idType = CounterpartyIdentifiers.NAME_ALIAS,
                            normalizedValue = aliasValue,
                            source = "USER",
                            confidence = 1.0,
                            lastSeenAtEpochMs = now,
                            createdAtEpochMs = now,
                            updatedAtEpochMs = now,
                            deletedAtEpochMs = null
                        )
                    )
                }
            }
            if (dao.renameCounterparty(counterparty.id, displayName, now) == 0) {
                return@withTransaction false
            }
            transactionDao.renameMerchantRows(counterparty.id, counterparty.displayName, displayName, now)
            true
        }
    }
}
