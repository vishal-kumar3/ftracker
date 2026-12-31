package com.ftracker.mobile.feature.transactions.domain

import com.ftracker.mobile.core.transactions.TeachSpan
import com.ftracker.mobile.core.transactions.TransactionAlertInput
import com.ftracker.mobile.core.transactions.TransactionParseResult
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.io.Reader
import java.io.Writer
import com.ftracker.mobile.feature.transactions.domain.ExportPrivacy

interface TransactionInboxRepository {
    fun observeInbox(): Flow<List<TransactionInboxItem>>
    /** [observeInbox] without rows already filed, so screens never reload the whole ledger to show the Inbox. */
    fun observePendingInbox(): Flow<List<TransactionInboxItem>> = observeInbox()
    fun observeCaptureCounts(dayStartEpochMs: Long): Flow<CaptureCounts> = flowOf(CaptureCounts())
    /** Alerts the user removed from Inbox since [sinceEpochMs]. */
    fun observeRemovedCount(sinceEpochMs: Long): Flow<Int> = flowOf(0)
    suspend fun capture(input: TransactionAlertInput, result: TransactionParseResult): Unit
    suspend fun reparseUnmatchedAlerts(): Int
    suspend fun unmatchedAlertForTeach(alertId: String): UnmatchedTeachAlert? = null
    suspend fun teachUnmatchedAlert(alertId: String, spans: List<TeachSpan>): Boolean = false
    suspend fun backfillCaptureMetadata(): Int = 0
    /** Null for rows the user typed in themselves. */
    suspend fun bankMessage(alertId: String): BankMessage? = null
    suspend fun approve(transactionId: String, categoryId: String? = null): Boolean
    suspend fun creditCardNeedingLimit(transactionId: String): String?
    suspend fun setCreditLimit(accountId: String, creditLimitMinor: Long): Boolean
    suspend fun editAndApprove(update: TransactionCandidateUpdate): Boolean
    suspend fun assignAccount(transactionId: String, accountId: String, rememberAlias: Boolean): Boolean = false
    suspend fun countSimilarToCounterparty(counterpartyId: String): Int = 0
    suspend fun applyCounterpartyToSimilar(counterpartyId: String): Int = 0
    suspend fun counterpartyIdForTransaction(transactionId: String): String? = null
    suspend fun linkVpa(counterpartyId: String, vpa: String): Int = 0
    suspend fun linkVpa(counterpartyId: String, vpa: String, applyToPast: Boolean): Int =
        linkVpa(counterpartyId, vpa)
    /** "This is me": [vpa] is the user's own, landing in [accountId]. Returns the past rows marked. */
    suspend fun linkOwnVpa(accountId: String, vpa: String, applyToPast: Boolean): Int = 0
    suspend fun restoreCounterpartyIdentifier(identifierId: String): Boolean = false
    suspend fun splitCounterparty(
        counterpartyId: String,
        identifierIds: List<String>,
        newName: String
    ): String? = null
    suspend fun undoSplitCounterparty(
        originalId: String,
        splitId: String,
        identifierIds: List<String>
    ): Boolean = false
    suspend fun createManual(create: ManualTransactionCreate): TransactionSyncItem
    /** The stored row, deleted or not. Sync Mode uses it for its newer-timestamp check. */
    suspend fun findTransaction(transactionId: String): TransactionEntity? = null
    suspend fun unapprove(transactionId: String): Boolean
    suspend fun reject(transactionId: String): Boolean
    suspend fun unreject(transactionId: String): Boolean

    /** Clears the possible-duplicate flag on an Inbox row; returns the twin id it pointed at (for Undo), or null. */
    suspend fun markNotDuplicate(transactionId: String): String? = null

    /** Undo of [markNotDuplicate]. */
    suspend fun restorePossibleDuplicate(transactionId: String, duplicateOfId: String): Boolean = false
    suspend fun dismiss(alertId: String): Boolean
    suspend fun undismiss(alertId: String): Boolean
    suspend fun clearInbox(): Int
    suspend fun exportLedgerCsv(options: CsvExportOptions, writer: Writer): Int
    suspend fun exportCardStatementsCsv(writer: Writer, privacy: ExportPrivacy = ExportPrivacy.MASKED): Int
    suspend fun importLedgerCsv(reader: Reader): CsvImportResult =
        CsvImportResult(0, 0, 0, 0)
    suspend fun listTransactionsForSync(cursor: TransactionSyncCursor, limit: Int): TransactionSyncPage
    suspend fun listCounterpartiesForSync(cursor: TransactionSyncCursor, limit: Int): CounterpartySyncPage =
        CounterpartySyncPage(emptyList(), null)
    suspend fun updateCategoryIfNewer(update: CategorySyncUpdate): SyncMutationResult
    suspend fun updateAnnotationsIfNewer(update: AnnotationsSyncUpdate): SyncMutationResult
    suspend fun softDeleteIfNewer(update: DeleteSyncUpdate): SyncMutationResult
    /** Undo for a ledger delete: clears the tombstone with a newer updatedAt, keeps it reviewed. */
    suspend fun restoreDeleted(transactionId: String): Boolean
    suspend fun importStatementTransactions(request: StatementImportRequest): StatementImportResult
}
