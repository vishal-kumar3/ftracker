package com.ftracker.mobile.feature.counterparties.data

import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyRepository
import com.ftracker.mobile.feature.transactions.data.CounterpartyLearner
import com.ftracker.mobile.feature.transactions.data.MergeUndo
import com.ftracker.mobile.feature.transactions.data.SplitUndo
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyDao
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyIdentifierEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionInboxDao
import java.time.Clock

class RoomCounterpartyRepository(
    database: FtrackerDatabase,
    private val dao: CounterpartyDao = database.counterpartyDao(),
    private val transactionDao: TransactionInboxDao = database.transactionInboxDao(),
    private val clock: Clock = Clock.systemUTC(),
    private val learner: CounterpartyLearner = CounterpartyLearner(dao, transactionDao, database)
) : CounterpartyRepository {
    override suspend fun listLive(): List<CounterpartyEntity> =
        dao.listLive().filter { row -> row.kind != "OWN_ACCOUNT" }
    override suspend fun find(id: String): CounterpartyEntity? = dao.findCounterparty(id)
    override suspend fun listIdentifiers(counterpartyId: String): List<CounterpartyIdentifierEntity> =
        dao.listIdentifiers(counterpartyId)
    override suspend fun listTransactions(counterpartyId: String): List<TransactionEntity> =
        transactionDao.listByCounterparty(counterpartyId)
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
}
