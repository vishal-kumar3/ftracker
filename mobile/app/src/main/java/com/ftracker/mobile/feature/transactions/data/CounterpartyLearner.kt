package com.ftracker.mobile.feature.transactions.data

import com.ftracker.mobile.core.transactions.CounterpartyIdentifiers
import com.ftracker.mobile.core.transactions.IdentifierKey
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyDao
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyIdentifierEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionInboxDao
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import java.util.UUID

data class MergeUndo(
    val fromId: String,
    val intoId: String,
    val identifierIds: List<String>,
    val transactionIds: List<String>
)

class CounterpartyLearner(
    private val dao: CounterpartyDao,
    private val transactionDao: TransactionInboxDao,
    private val database: RoomDatabase? = null
) {
    suspend fun ensureOwnAccount(account: AccountEntity, now: Long): String {
        val label: String = AccountLabel(account)
        val id: String = "own-${account.id}"
        val run: suspend () -> String = run@{
            val existing: CounterpartyEntity? = dao.findByOwnAccountAnyState(account.id)
            if (existing != null) {
                dao.restoreAndRefreshOwnAccount(existing.id, account.id, label, now)
                val aliasValue: String = CounterpartyIdentifiers.normalizeName(label)
                val alias: CounterpartyIdentifierEntity? =
                    dao.findIdentifierAnyState(CounterpartyIdentifiers.NAME_ALIAS, aliasValue)
                if (alias != null) {
                    dao.restoreAndRepointIdentifier(
                        alias.id, existing.id, "PARSER", now
                    )
                } else {
                    dao.insertIdentifier(CounterpartyIdentifierEntity(
                        id = "own-alias-${account.id}",
                        counterpartyId = existing.id,
                        idType = CounterpartyIdentifiers.NAME_ALIAS,
                        normalizedValue = aliasValue,
                        source = "PARSER",
                        confidence = 1.0,
                        lastSeenAtEpochMs = now,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now,
                        deletedAtEpochMs = null
                    ))
                }
                return@run existing.id
            }
            dao.findByOwnAccount(account.id)?.let { return@run it.id }
            val counterparty = CounterpartyEntity(
                id = id,
                kind = "OWN_ACCOUNT",
                displayName = label,
                defaultCategoryId = null,
                ownAccountId = account.id,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
                deletedAtEpochMs = null
            )
            dao.insertCounterparty(counterparty)
            dao.insertIdentifier(
                CounterpartyIdentifierEntity(
                    id = "own-alias-${account.id}",
                    counterpartyId = id,
                    idType = CounterpartyIdentifiers.NAME_ALIAS,
                    normalizedValue = CounterpartyIdentifiers.normalizeName(label),
                    source = "PARSER",
                    confidence = 1.0,
                    lastSeenAtEpochMs = now,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now,
                    deletedAtEpochMs = null
                )
            )
            id
        }
        return if (database != null) database.withTransaction { run() } else run()
    }
    private fun AccountLabel(account: AccountEntity): String =
        "${account.bankCode ?: "Account"} ••${account.lastDigits ?: "----"}"
    suspend fun merge(fromId: String, intoId: String, now: Long): MergeUndo? {
        if (fromId == intoId) return null
        val run: suspend () -> MergeUndo? = run@{
            val source: CounterpartyEntity = dao.findCounterparty(fromId) ?: return@run null
            val target: CounterpartyEntity = dao.findCounterparty(intoId) ?: return@run null
            if (source.kind == "OWN_ACCOUNT" || target.deletedAtEpochMs != null) {
                return@run null
            }
            val identifierIds: List<String> = dao.listIdentifiers(fromId).map { it.id }
            val transactionIds: List<String> = transactionDao.idsByCounterparty(fromId)
            dao.moveIdentifiers(fromId, intoId, now)
            transactionDao.moveTransactions(fromId, intoId, now)
            dao.repointMerchantRules(fromId, intoId, now)
            dao.softDelete(fromId, now)
            MergeUndo(fromId, intoId, identifierIds, transactionIds)
        }
        return if (database != null) database.withTransaction { run() } else run()
    }
    suspend fun undoMerge(undo: MergeUndo, now: Long): Unit {
        val run: suspend () -> Unit = {
            dao.restore(undo.fromId, now)
            dao.moveSome(undo.identifierIds, undo.fromId, now)
            transactionDao.restoreCounterparty(undo.transactionIds, undo.fromId, now)
            dao.repointMerchantRules(undo.intoId, undo.fromId, now)
        }
        if (database != null) database.withTransaction { run() } else run()
    }
    suspend fun split(counterpartyId: String, identifierIds: List<String>, newName: String, now: Long): String {
        val id: String = UUID.randomUUID().toString()
        val run: suspend () -> String = {
            dao.insertCounterparty(
                CounterpartyEntity(
                    id = id,
                    kind = "MERCHANT",
                    displayName = newName,
                    defaultCategoryId = null,
                    ownAccountId = null,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now,
                    deletedAtEpochMs = null
                )
            )
            dao.moveSome(identifierIds, id, now)
            id
        }
        return if (database != null) database.withTransaction { run() } else run()
    }
    suspend fun forget(identifierId: String, now: Long): Int =
        dao.forgetIdentifier(identifierId, now)
    suspend fun resolve(keys: List<IdentifierKey>): CounterpartyEntity? {
        for (key in keys) {
            dao.findByIdentifier(key.idType, key.value)?.let { return it }
        }
        return null
    }
    suspend fun learn(transactionId: String, merchantName: String, userCategoryId: String?, keys: List<IdentifierKey>, nowEpochMs: Long): String {
        val restoredCounterparty: CounterpartyEntity? = keys.firstNotNullOfOrNull { key ->
            dao.findIdentifierAnyState(key.idType, key.value)?.let { identifier ->
                dao.findCounterparty(identifier.counterpartyId)
            }
        }
        val counterparty: CounterpartyEntity = resolve(keys) ?: restoredCounterparty ?: CounterpartyEntity(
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
            val existingIdentifier: CounterpartyIdentifierEntity? =
                dao.findIdentifierAnyState(key.idType, key.value)
            if (existingIdentifier != null) {
                dao.restoreAndRepointIdentifier(
                    existingIdentifier.id,
                    counterparty.id,
                    "USER",
                    nowEpochMs
                )
                continue
            }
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
