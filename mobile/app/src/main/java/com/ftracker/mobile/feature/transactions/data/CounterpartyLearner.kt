package com.ftracker.mobile.feature.transactions.data

import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.core.transactions.CounterpartyIdentifiers
import com.ftracker.mobile.core.transactions.IdentifierKey
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyDao
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyIdentifierEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionFactDao
import com.ftracker.mobile.feature.transactions.data.local.TransactionInboxDao
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

data class MergeUndo(
    val fromId: String,
    val intoId: String,
    val identifierIds: List<String>,
    val transactionIds: List<String>,
    /** The target took the source's auto-approve opt-out, so undo gives it back. */
    val didOptOutTarget: Boolean = false
)

data class SplitUndo(
    val originalId: String,
    val splitId: String,
    val identifierIds: List<String>
)

class CounterpartyLearner(
    private val dao: CounterpartyDao,
    private val transactionDao: TransactionInboxDao,
    private val database: RoomDatabase? = null,
    private val factDao: TransactionFactDao? = (database as? FtrackerDatabase)?.transactionFactDao()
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
            val didOptOutTarget: Boolean = !source.isAutoApproveAllowed && target.isAutoApproveAllowed
            if (didOptOutTarget) {
                dao.setAutoApproveAllowed(intoId, false, now)
            }
            dao.softDelete(fromId, now)
            MergeUndo(fromId, intoId, identifierIds, transactionIds, didOptOutTarget)
        }
        return if (database != null) database.withTransaction { run() } else run()
    }
    suspend fun undoMerge(undo: MergeUndo, now: Long): Unit {
        val run: suspend () -> Unit = {
            dao.restore(undo.fromId, now)
            dao.moveSome(undo.identifierIds, undo.fromId, now)
            // SQLite before 3.32 (Android < 11) caps one statement at 999 variables.
            undo.transactionIds.chunked(500).forEach { ids ->
                transactionDao.restoreCounterparty(ids, undo.fromId, now)
            }
            dao.repointMerchantRules(undo.intoId, undo.fromId, now)
            if (undo.didOptOutTarget) {
                dao.setAutoApproveAllowed(undo.intoId, true, now)
            }
        }
        if (database != null) database.withTransaction { run() } else run()
    }
    suspend fun split(counterpartyId: String, identifierIds: List<String>, newName: String, now: Long): String? {
        val name: String = newName.trim()
        if (name.isEmpty() || identifierIds.isEmpty()) {
            return null
        }
        val run: suspend () -> String? = run@{
            val source: CounterpartyEntity = dao.findCounterparty(counterpartyId) ?: return@run null
            if (source.kind == "OWN_ACCOUNT") {
                return@run null
            }
            val owned: Set<String> = dao.listIdentifiers(counterpartyId).map { it.id }.toSet()
            val moving: List<String> = identifierIds.filter { id -> id in owned }
            if (moving.isEmpty()) {
                return@run null
            }
            val id: String = UUID.randomUUID().toString()
            dao.insertCounterparty(
                CounterpartyEntity(
                    id = id,
                    kind = "MERCHANT",
                    displayName = name,
                    defaultCategoryId = null,
                    ownAccountId = null,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now,
                    deletedAtEpochMs = null,
                    isAutoApproveAllowed = source.isAutoApproveAllowed
                )
            )
            dao.moveSome(moving, id, now)
            id
        }
        return if (database != null) database.withTransaction { run() } else run()
    }
    suspend fun undoSplit(undo: SplitUndo, now: Long): Boolean {
        val run: suspend () -> Boolean = run@{
            dao.findCounterparty(undo.originalId) ?: return@run false
            dao.moveSome(undo.identifierIds, undo.originalId, now)
            val remainingIds: List<CounterpartyIdentifierEntity> = dao.listIdentifiers(undo.splitId)
            val remainingTxns: List<TransactionEntity> = transactionDao.listByCounterparty(undo.splitId)
            if (remainingIds.isEmpty() && remainingTxns.isEmpty()) {
                dao.softDelete(undo.splitId, now)
            }
            true
        }
        return if (database != null) database.withTransaction { run() } else run()
    }
    /** Points a payee identifier at the user's own account, so matching alerts are proposed as transfers. */
    suspend fun rememberOwnPayee(account: AccountEntity, key: IdentifierKey, now: Long): String {
        val counterpartyId: String = ensureOwnAccount(account, now)
        val existing: CounterpartyIdentifierEntity? = dao.findIdentifierAnyState(key.idType, key.value)
        if (existing != null) {
            dao.restoreAndRepointIdentifier(existing.id, counterpartyId, "USER", now)
        } else {
            dao.insertIdentifier(
                CounterpartyIdentifierEntity(
                    id = UUID.randomUUID().toString(),
                    counterpartyId = counterpartyId,
                    idType = key.idType,
                    normalizedValue = key.value,
                    source = "USER",
                    confidence = 1.0,
                    lastSeenAtEpochMs = now,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now,
                    deletedAtEpochMs = null
                )
            )
        }
        return counterpartyId
    }
    suspend fun forgetOwnPayee(key: IdentifierKey, now: Long): Unit {
        if (dao.findByIdentifier(key.idType, key.value)?.kind != "OWN_ACCOUNT") return
        dao.findIdentifierAnyState(key.idType, key.value)?.let { dao.forgetIdentifier(it.id, now) }
    }
    suspend fun forget(identifierId: String, now: Long): Int =
        dao.forgetIdentifier(identifierId, now)
    suspend fun restoreIdentifier(identifierId: String, now: Long): Boolean {
        val identifier: CounterpartyIdentifierEntity = dao.findIdentifier(identifierId) ?: return false
        if (identifier.deletedAtEpochMs == null) {
            return true
        }
        return dao.restoreIdentifier(identifierId, now) > 0
    }
    suspend fun linkVpa(
        counterpartyId: String,
        vpa: String,
        now: Long,
        applyToPast: Boolean = true
    ): Int {
        val normalized: String = CounterpartyIdentifiers.canonicalVpa(vpa)
        if (normalized.isEmpty() || !normalized.contains("@")) {
            return 0
        }
        val run: suspend () -> Int = run@{
            val counterparty: CounterpartyEntity = dao.findCounterparty(counterpartyId) ?: return@run 0
            if (counterparty.kind == "OWN_ACCOUNT") {
                return@run 0
            }
            val existing: CounterpartyIdentifierEntity? =
                dao.findIdentifierAnyState(CounterpartyIdentifiers.VPA, normalized)
            if (existing != null) {
                dao.restoreAndRepointIdentifier(existing.id, counterparty.id, "USER", now)
            } else {
                dao.insertIdentifier(
                    CounterpartyIdentifierEntity(
                        id = UUID.randomUUID().toString(),
                        counterpartyId = counterparty.id,
                        idType = CounterpartyIdentifiers.VPA,
                        normalizedValue = normalized,
                        source = "USER",
                        confidence = 1.0,
                        lastSeenAtEpochMs = now,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now,
                        deletedAtEpochMs = null
                    )
                )
            }
            val past: List<TransactionEntity> = transactionDao.listByVpa(normalized)
            val seenAliases: List<String> = seenAlertAliases(past, normalized)
            for (alias: String in seenAliases) {
                upsertNameAlias(counterparty.id, alias, now)
            }
            if (!applyToPast) {
                return@run 0
            }
            var linked: Int = 0
            for (row: TransactionEntity in past) {
                val fillName: Boolean = CounterpartyIdentifiers.shouldFillLinkedMerchant(
                    row.merchantName,
                    normalized,
                    seenAliases
                )
                val merchantName: String? = if (fillName) counterparty.displayName else row.merchantName
                if (transactionDao.fillLinkedCounterparty(
                        row.id,
                        counterparty.id,
                        merchantName,
                        counterparty.defaultCategoryId,
                        now
                    ) > 0
                ) {
                    linked += 1
                }
            }
            linked
        }
        return if (database != null) database.withTransaction { run() } else run()
    }
    private suspend fun seenAlertAliases(rows: List<TransactionEntity>, vpa: String): List<String> {
        val aliases: MutableList<String> = mutableListOf()
        for (row: TransactionEntity in rows) {
            val raw: String? = factDao?.findByAlertId(row.sourceAlertId)?.merchantRaw?.trim()
            if (!raw.isNullOrBlank() && !CounterpartyIdentifiers.looksLikeVpaMerchant(raw, vpa)) {
                aliases += raw
            }
            val merchant: String? = row.merchantName?.trim()
            if (merchant.isNullOrBlank() || CounterpartyIdentifiers.looksLikeVpaMerchant(merchant, vpa)) {
                continue
            }
            val matchesRaw: Boolean = raw != null && merchant.equals(raw, ignoreCase = true)
            if (!row.isReviewed || matchesRaw) {
                aliases += merchant
            }
        }
        return aliases.distinct()
    }
    private suspend fun upsertNameAlias(counterpartyId: String, alias: String, now: Long): Unit {
        val normalized: String = CounterpartyIdentifiers.normalizeName(alias)
        if (normalized.length < 2) {
            return
        }
        val existing: CounterpartyIdentifierEntity? =
            dao.findIdentifierAnyState(CounterpartyIdentifiers.NAME_ALIAS, normalized)
        if (existing != null) {
            dao.restoreAndRepointIdentifier(existing.id, counterpartyId, "USER", now)
            return
        }
        dao.insertIdentifier(
            CounterpartyIdentifierEntity(
                id = UUID.randomUUID().toString(),
                counterpartyId = counterpartyId,
                idType = CounterpartyIdentifiers.NAME_ALIAS,
                normalizedValue = normalized,
                source = "USER",
                confidence = 1.0,
                lastSeenAtEpochMs = now,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
                deletedAtEpochMs = null
            )
        )
    }
    suspend fun createNamed(displayName: String, kind: String, now: Long): String? {
        val name: String = displayName.trim()
        if (name.isEmpty()) {
            return null
        }
        val id: String = UUID.randomUUID().toString()
        dao.insertCounterparty(
            CounterpartyEntity(
                id = id,
                kind = kind,
                displayName = name,
                defaultCategoryId = null,
                ownAccountId = null,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
                deletedAtEpochMs = null
            )
        )
        return id
    }
    suspend fun resolve(keys: List<IdentifierKey>): CounterpartyEntity? {
        for (key in keys) {
            dao.findByIdentifier(key.idType, key.value)?.let { return it }
        }
        return null
    }
    suspend fun learn(transactionId: String, merchantName: String, userCategoryId: String?, keys: List<IdentifierKey>, nowEpochMs: Long): String {
        val restoredCounterparty: CounterpartyEntity? = keys.firstNotNullOfOrNull { key ->
            dao.findIdentifierAnyState(key.idType, key.value)?.let { identifier ->
                // A forgotten "my own account" link must not pull a normal payee back to that account.
                dao.findCounterparty(identifier.counterpartyId)?.takeIf { it.kind != "OWN_ACCOUNT" }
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
    suspend fun learnFromStatement(transactionId: String, descriptionRaw: String, nowEpochMs: Long): Unit {
        val keys: List<IdentifierKey> = CounterpartyIdentifiers.fromStatementText(descriptionRaw)
        if (keys.isEmpty()) {
            return
        }
        val row: TransactionEntity = transactionDao.findTransactionById(transactionId) ?: return
        val counterpartyId: String = row.counterpartyId ?: return
        val counterparty: CounterpartyEntity = dao.findCounterparty(counterpartyId) ?: return
        if (counterparty.kind == "OWN_ACCOUNT") {
            return
        }
        for (key: IdentifierKey in keys) {
            val existing: CounterpartyIdentifierEntity? = dao.findIdentifierAnyState(key.idType, key.value)
            if (existing != null) {
                if (existing.deletedAtEpochMs != null || existing.counterpartyId != counterparty.id) {
                    continue
                }
                dao.touchIdentifier(existing.id, nowEpochMs)
                continue
            }
            dao.insertIdentifier(
                CounterpartyIdentifierEntity(
                    id = UUID.randomUUID().toString(),
                    counterpartyId = counterparty.id,
                    idType = key.idType,
                    normalizedValue = key.value,
                    source = CounterpartyIdentifiers.STATEMENT,
                    confidence = 0.5,
                    lastSeenAtEpochMs = nowEpochMs,
                    createdAtEpochMs = nowEpochMs,
                    updatedAtEpochMs = nowEpochMs,
                    deletedAtEpochMs = null
                )
            )
        }
    }
    suspend fun similar(counterpartyId: String): List<TransactionEntity> {
        val aliases: Set<String> = dao.listIdentifiers(counterpartyId)
            .filter { it.idType == CounterpartyIdentifiers.NAME_ALIAS }.map { it.normalizedValue }.toSet()
        if (aliases.isEmpty()) return emptyList()
        val rows: List<TransactionEntity> = transactionDao.listUnlinkedNamed()
        // Callers are on Main; this regex pass covers every unlinked row in the ledger.
        return withContext(Dispatchers.Default) {
            rows.groupBy { it.merchantName }
                .filterKeys { CounterpartyIdentifiers.normalizeName(it) in aliases }
                .values.flatten()
        }
    }
    suspend fun applyToSimilar(counterpartyId: String, nowEpochMs: Long): Int {
        val categoryId: String? = dao.findCounterparty(counterpartyId)?.defaultCategoryId
        return similar(counterpartyId).map { it.id }.chunked(500)
            .sumOf { ids -> transactionDao.linkSimilar(ids, counterpartyId, categoryId, nowEpochMs) }
    }
}
