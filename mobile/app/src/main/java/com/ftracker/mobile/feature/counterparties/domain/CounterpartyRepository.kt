package com.ftracker.mobile.feature.counterparties.domain

import com.ftracker.mobile.feature.transactions.data.MergeUndo
import com.ftracker.mobile.feature.transactions.data.SplitUndo
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyIdentifierEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity

interface CounterpartyRepository {
    suspend fun listLive(): List<CounterpartyEntity>
    suspend fun find(id: String): CounterpartyEntity?
    /** Like [find], but also returns a soft-deleted (merged away) row. */
    suspend fun findAnyState(id: String): CounterpartyEntity?
    suspend fun listIdentifiers(counterpartyId: String): List<CounterpartyIdentifierEntity>
    suspend fun listTransactions(counterpartyId: String): List<TransactionEntity>
    /** Live rows of every counterparty in [startEpochMs, endEpochMs), for the list screen's one-query totals. */
    suspend fun listLinkedTransactions(startEpochMs: Long, endEpochMs: Long): List<TransactionEntity>
    suspend fun listAllIdentifiers(): List<CounterpartyIdentifierEntity>
    suspend fun merge(fromId: String, intoId: String): MergeUndo?
    suspend fun undoMerge(undo: MergeUndo): Boolean
    suspend fun forgetIdentifier(identifierId: String): Int
    suspend fun restoreIdentifier(identifierId: String): Boolean
    suspend fun split(counterpartyId: String, identifierIds: List<String>, newName: String): String?
    suspend fun undoSplit(undo: SplitUndo): Boolean
    suspend fun linkVpa(counterpartyId: String, vpa: String, applyToPast: Boolean): Int
    suspend fun countPastByVpa(vpa: String): Int
    suspend fun seenAsName(vpa: String): String?
    suspend fun create(displayName: String, kind: String): String?
    suspend fun setAutoApproveAllowed(id: String, isAllowed: Boolean): Unit = Unit
    suspend fun rename(id: String, name: String): Boolean = false
    suspend fun undoRename(id: String, name: String): Boolean = false
}
