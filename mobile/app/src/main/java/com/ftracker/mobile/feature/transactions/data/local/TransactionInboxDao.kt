package com.ftracker.mobile.feature.transactions.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.ftracker.mobile.feature.accounts.domain.CardPayment
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionInboxDao {
    @Query("""
        UPDATE transactions
        SET accountId = :accountId,
            instrumentType = :instrumentType,
            updatedAtEpochMs = MAX(updatedAtEpochMs + 1, :now)
        WHERE id = :id
    """)
    suspend fun assignAccount(id: String, accountId: String, instrumentType: String, now: Long): Int
    @Query("UPDATE transactions SET counterpartyId = :to, updatedAtEpochMs = MAX(updatedAtEpochMs + 1, :now) WHERE counterpartyId = :from")
    suspend fun moveTransactions(from: String, to: String, now: Long): Int
    @Query("SELECT id FROM transactions WHERE counterpartyId = :id")
    suspend fun idsByCounterparty(id: String): List<String>
    @Query("UPDATE transactions SET counterpartyId = :id, updatedAtEpochMs = MAX(updatedAtEpochMs + 1, :now) WHERE id IN (:ids)")
    suspend fun restoreCounterparty(ids: List<String>, id: String, now: Long): Int
    @Query("UPDATE transactions SET counterpartyId = :counterpartyId, updatedAtEpochMs = MAX(updatedAtEpochMs + 1, :now) WHERE id = :id")
    suspend fun setCounterparty(id: String, counterpartyId: String, now: Long): Int
    @Query("""
        UPDATE transactions
        SET merchantName = :newName, updatedAtEpochMs = MAX(updatedAtEpochMs + 1, :now)
        WHERE counterpartyId = :counterpartyId AND merchantName = :oldName
    """)
    suspend fun renameMerchantRows(counterpartyId: String, oldName: String, newName: String, now: Long): Int
    @Query("SELECT * FROM transactions WHERE counterpartyId IS NULL AND merchantName IS NOT NULL AND isReviewed = 1 AND deletedAtEpochMs IS NULL")
    suspend fun listUnlinkedNamed(): List<TransactionEntity>
    @Query("SELECT * FROM transactions WHERE counterpartyId = :counterpartyId AND deletedAtEpochMs IS NULL")
    suspend fun listByCounterparty(counterpartyId: String): List<TransactionEntity>
    @Query("""
        SELECT * FROM transactions
        WHERE counterpartyId IS NOT NULL AND deletedAtEpochMs IS NULL
          AND occurredAtEpochMs >= :startEpochMs AND occurredAtEpochMs < :endEpochMs
    """)
    suspend fun listLinkedBetween(startEpochMs: Long, endEpochMs: Long): List<TransactionEntity>
    @Query("""
        SELECT t.* FROM transactions t
        LEFT JOIN transaction_facts f ON f.sourceAlertId = t.sourceAlertId
        WHERE t.deletedAtEpochMs IS NULL
          AND (
            LOWER(IFNULL(f.payeeVpa, '')) = :vpa
            OR LOWER(IFNULL(f.payerVpa, '')) = :vpa
            OR LOWER(IFNULL(t.merchantName, '')) = :vpa
          )
    """)
    suspend fun listByVpa(vpa: String): List<TransactionEntity>
    @Query("""
        UPDATE transactions
        SET counterpartyId = :counterpartyId,
            merchantName = :merchantName,
            categoryId = COALESCE(categoryId, :categoryId),
            updatedAtEpochMs = MAX(updatedAtEpochMs + 1, :now)
        WHERE id = :id
    """)
    suspend fun fillLinkedCounterparty(
        id: String,
        counterpartyId: String,
        merchantName: String?,
        categoryId: String?,
        now: Long
    ): Int
    @Query("""
        UPDATE transactions SET counterpartyId = :counterpartyId, categoryId = COALESCE(categoryId, :categoryId),
            updatedAtEpochMs = MAX(updatedAtEpochMs + 1, :now)
        WHERE id IN (:ids)
    """)
    suspend fun linkSimilar(ids: List<String>, counterpartyId: String, categoryId: String?, now: Long): Int
    @Query("""SELECT t.* FROM transactions t JOIN accounts a ON t.accountId = a.id
        WHERE t.reference = :reference AND t.amountMinor = :amount AND t.currencyCode = :currency
        AND t.channel = :channel AND t.occurredAtEpochMs BETWEEN :start AND :end
        AND t.deletedAtEpochMs IS NULL AND a.isApproved AND NOT a.isArchived AND a.deletedAtEpochMs IS NULL
        AND a.kind IN ('BANK','DEBIT_CARD') LIMIT 2""")
    suspend fun transferEvidence(reference: String, amount: Long, currency: String, channel: String, start: Long, end: Long): List<TransactionEntity>

    @Query("""UPDATE transactions SET type = 'TRANSFER', accountId = :source, transferCounterpartyAccountId = :target,
        instrumentType = :instrument, instrumentLastDigits = :digits, sourceBankCode = :bank,
        availableBalanceMinor = :balance, updatedAtEpochMs = MAX(updatedAtEpochMs + 1, :now)
        WHERE id = :id""")
    suspend fun recordOwnTransfer(id: String, source: String, target: String, instrument: String, digits: String?, bank: String?, balance: Long?, now: Long)

    @Query("""UPDATE transactions SET type = :type, transferCounterpartyAccountId = :target, tagsJson = :tagsJson,
        counterpartyId = :counterpartyId, updatedAtEpochMs = MAX(updatedAtEpochMs + 1, :now)
        WHERE id = :id""")
    suspend fun setOwnTransfer(id: String, type: String, target: String?, tagsJson: String?, counterpartyId: String?, now: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAlert(alert: CapturedAlertEntity): Long

    @Query("UPDATE captured_alerts SET lastSeenAtEpochMs = :seenAt WHERE fingerprint = :fingerprint")
    suspend fun updateLastSeen(fingerprint: String, seenAt: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTransaction(transaction: TransactionEntity): Long

    @Transaction
    @Query(
        """
        SELECT * FROM captured_alerts
        WHERE dismissedAtEpochMs IS NULL
          AND NOT EXISTS (
            SELECT 1 FROM transactions
            WHERE transactions.sourceAlertId = captured_alerts.id
              AND transactions.deletedAtEpochMs IS NOT NULL
        )
        ORDER BY postedAtEpochMs DESC
        """
    )
    fun observeInbox(): Flow<List<CapturedAlertWithTransaction>>

    @Transaction
    @Query(
        """
        SELECT * FROM captured_alerts
        WHERE dismissedAtEpochMs IS NULL
          AND NOT EXISTS (
            SELECT 1 FROM transactions
            WHERE transactions.sourceAlertId = captured_alerts.id
              AND (transactions.deletedAtEpochMs IS NOT NULL OR transactions.isReviewed = 1)
        )
        ORDER BY postedAtEpochMs DESC
        """
    )
    fun observePendingInbox(): Flow<List<CapturedAlertWithTransaction>>

    @Query(
        """
        SELECT COUNT(*) FROM captured_alerts
        WHERE firstSeenAtEpochMs >= :epochMs
          AND sourcePackage != 'manual.entry'
        """
    )
    fun readSince(epochMs: Long): Flow<Int>

    @Query(
        """
        SELECT COUNT(*) FROM captured_alerts
        WHERE firstSeenAtEpochMs >= :epochMs
          AND hasParsedTransaction = 0
          AND dismissedAtEpochMs IS NULL
          AND sourcePackage != 'manual.entry'
        """
    )
    fun notUnderstoodSince(epochMs: Long): Flow<Int>

    @Query(
        """
        SELECT MAX(postedAtEpochMs) FROM captured_alerts
        WHERE firstSeenAtEpochMs >= :epochMs
          AND sourcePackage != 'manual.entry'
        """
    )
    fun lastAlertSince(epochMs: Long): Flow<Long?>

    @Query(
        """
        SELECT id FROM captured_alerts
        WHERE dismissedAtEpochMs >= :epochMs
          AND isNoise = 0
          AND NOT EXISTS (
            SELECT 1 FROM transactions
            WHERE transactions.sourceAlertId = captured_alerts.id AND transactions.isReviewed = 1
          )
        """
    )
    fun removedSince(epochMs: Long): Flow<List<String>>

    @Query("SELECT id FROM captured_alerts WHERE dismissedAtEpochMs IS NULL")
    suspend fun listUndismissedAlertIds(): List<String>

    @Query(
        """
        SELECT transactions.id AS transactionId,
               COALESCE(twin.isReviewed, 0) AS twinReviewed,
               twin.merchantName AS twinMerchantName,
               twin.amountMinor AS twinAmountMinor,
               twin.occurredAtEpochMs AS twinOccurredAtEpochMs
        FROM transactions
        LEFT JOIN transactions twin
          ON twin.id = transactions.possibleDuplicateOfId
         AND twin.deletedAtEpochMs IS NULL
        WHERE transactions.deletedAtEpochMs IS NULL
          AND transactions.isReviewed = 0
          AND transactions.possibleDuplicateOfId IS NOT NULL
          AND twin.id IS NOT NULL
        """
    )
    fun observeInboxTwinStates(): Flow<List<InboxTwinState>>

    @Query(
        """
        UPDATE captured_alerts
        SET dismissedAtEpochMs = :dismissedAt
        WHERE id = :alertId AND dismissedAtEpochMs IS NULL
        """
    )
    suspend fun dismissAlert(alertId: String, dismissedAt: Long): Int

    @Query(
        """
        UPDATE captured_alerts
        SET parserVersion = :parserVersion,
            isNoise = 1,
            noiseReason = :noiseReason,
            dismissedAtEpochMs = :dismissedAt
        WHERE id = :alertId
          AND hasParsedTransaction = 0
        """
    )
    suspend fun markAlertNoise(
        alertId: String,
        parserVersion: Int,
        noiseReason: String?,
        dismissedAt: Long
    ): Int

    @Query(
        """
        UPDATE captured_alerts
        SET dismissedAtEpochMs = :dismissedAt
        WHERE dismissedAtEpochMs IS NULL
        """
    )
    suspend fun dismissAllAlerts(dismissedAt: Long): Int

    @Query(
        """
        SELECT * FROM transactions
        WHERE deletedAtEpochMs IS NULL
        ORDER BY occurredAtEpochMs DESC, createdAtEpochMs DESC
        """
    )
    fun observeActiveTransactions(): Flow<List<TransactionEntity>>

    @Query(
        """
        SELECT * FROM transactions
        WHERE deletedAtEpochMs IS NULL
          AND id != :excludeId
          AND (possibleDuplicateOfId IS NULL OR possibleDuplicateOfId != :excludeId)
          AND reference = :reference
          AND type = :type
          AND amountMinor = :amountMinor
          AND occurredAtEpochMs BETWEEN :fromEpochMs AND :toEpochMs
        LIMIT 1
        """
    )
    suspend fun findByReference(
        reference: String,
        type: String,
        amountMinor: Long,
        fromEpochMs: Long,
        toEpochMs: Long,
        excludeId: String
    ): TransactionEntity?

    @Query(
        """
        SELECT COUNT(*) FROM transactions
        WHERE deletedAtEpochMs IS NULL
          AND accountId = :accountId
          AND type = 'CREDIT'
          AND amountMinor = :amountMinor
          AND tagsJson LIKE '%"repayment"%'
          AND occurredAtEpochMs BETWEEN :fromEpochMs AND :toEpochMs
        """
    )
    suspend fun countRepaymentsForCard(
        accountId: String,
        amountMinor: Long,
        fromEpochMs: Long,
        toEpochMs: Long
    ): Int

    @Query(
        """
        SELECT COUNT(*) FROM transactions
        WHERE deletedAtEpochMs IS NULL
          AND isReviewed = 1
          AND type = 'DEBIT'
          AND possibleDuplicateOfId IS NULL
          AND counterpartyId = :counterpartyId
          AND categoryId = :categoryId
        """
    )
    suspend fun countReviewedDebitsForCounterpartyCategory(
        counterpartyId: String,
        categoryId: String
    ): Int

    @Query(
        """
        SELECT COUNT(*) FROM transactions
        WHERE deletedAtEpochMs IS NULL
          AND isReviewed = 1
          AND type = 'DEBIT'
          AND possibleDuplicateOfId IS NULL
          AND categoryId = :categoryId
          AND merchantName IS NOT NULL
          AND LOWER(merchantName) LIKE '%' || :merchantNeedle || '%' ESCAPE '\'
        """
    )
    suspend fun countReviewedDebitsMatchingMerchant(
        categoryId: String,
        merchantNeedle: String
    ): Int

    @Query(
        """
        UPDATE transactions
        SET tagsJson = :tagsJson, updatedAtEpochMs = :updatedAt
        WHERE id = :id AND deletedAtEpochMs IS NULL
        """
    )
    suspend fun updateTagsJson(id: String, tagsJson: String?, updatedAt: Long): Int

    /** Reviewed money paid into a card: transfers to it, or credits on it tagged repayment / bill_payment. */
    @Query(
        """
        SELECT id, occurredAtEpochMs, amountMinor FROM transactions
        WHERE deletedAtEpochMs IS NULL
          AND isReviewed = 1
          AND possibleDuplicateOfId IS NULL
          AND (
            (type = 'TRANSFER' AND COALESCE(transferCounterpartyAccountId, accountId) = :accountId)
            OR (
              type = 'CREDIT'
              AND accountId = :accountId
              AND (tagsJson LIKE '%"repayment"%' OR tagsJson LIKE '%"bill_payment"%')
            )
          )
        ORDER BY occurredAtEpochMs ASC, id ASC
        """
    )
    suspend fun listCardPayments(accountId: String): List<CardPayment>

    @Query(
        """
        SELECT * FROM transactions
        WHERE deletedAtEpochMs IS NULL AND reference = :reference AND type = :type
        LIMIT 1
        """
    )
    suspend fun findByReferenceForReconcile(reference: String, type: String): TransactionEntity?

    @Query(
        """
        SELECT * FROM transactions
        WHERE deletedAtEpochMs IS NULL
          AND amountMinor = :amountMinor
          AND type = :type
          AND id != :excludeId
          AND (possibleDuplicateOfId IS NULL OR possibleDuplicateOfId != :excludeId)
          AND occurredAtEpochMs BETWEEN :fromEpochMs AND :toEpochMs
        ORDER BY occurredAtEpochMs DESC
        """
    )
    suspend fun listPossibleDuplicateCandidates(
        amountMinor: Long,
        type: String,
        fromEpochMs: Long,
        toEpochMs: Long,
        excludeId: String
    ): List<TransactionEntity>

    @Query(
        """
        UPDATE transactions
        SET type = CASE WHEN transferCounterpartyAccountId IS NOT NULL THEN 'TRANSFER' ELSE type END,
            isReviewed = 1,
            categoryId = COALESCE(:categoryId, categoryId),
            possibleDuplicateOfId = NULL,
            updatedAtEpochMs = :updatedAt
        WHERE id = :id AND deletedAtEpochMs IS NULL
        """
    )
    suspend fun approve(id: String, updatedAt: Long, categoryId: String?): Int

    @Query(
        """
        UPDATE transactions
        SET amountMinor = :amountMinor,
            merchantName = :merchantName,
            type = CASE WHEN transferCounterpartyAccountId IS NOT NULL OR :transferCounterpartyAccountId IS NOT NULL
                         THEN 'TRANSFER' ELSE :type END,
            channel = :channel,
            instrumentLastDigits = :instrumentLastDigits,
            accountId = :accountId,
            transferCounterpartyAccountId = :transferCounterpartyAccountId,
            note = :note,
            tagsJson = :tagsJson,
            occurredAtEpochMs = COALESCE(:occurredAtEpochMs, occurredAtEpochMs),
            isReviewed = 1,
            categoryId = COALESCE(:categoryId, categoryId),
            possibleDuplicateOfId = NULL,
            updatedAtEpochMs = :updatedAt
        WHERE id = :id AND deletedAtEpochMs IS NULL
        """
    )
    suspend fun editAndApprove(
        id: String,
        amountMinor: Long,
        merchantName: String?,
        type: String,
        channel: String,
        instrumentLastDigits: String?,
        accountId: String?,
        transferCounterpartyAccountId: String?,
        note: String?,
        tagsJson: String?,
        updatedAt: Long,
        categoryId: String?,
        occurredAtEpochMs: Long?
    ): Int

    @Query(
        """
        UPDATE transactions
        SET isReviewed = 0, possibleDuplicateOfId = :duplicateId, updatedAtEpochMs = :updatedAt
        WHERE id = :id AND deletedAtEpochMs IS NULL AND isReviewed = 1
        """
    )
    suspend fun unapproveWithDuplicate(id: String, duplicateId: String?, updatedAt: Long): Int

    // No updatedAtEpochMs bump: only unreviewed Inbox rows carry this link and Sync lists reviewed rows only,
    // so the web has nothing to LWW against; bumping would also reorder the sync cursor for no visible change.
    @Query(
        """
        UPDATE transactions
        SET possibleDuplicateOfId = NULL
        WHERE possibleDuplicateOfId = :id AND deletedAtEpochMs IS NULL
        """
    )
    suspend fun clearDuplicateLinksTo(id: String): Int

    /** "Not a duplicate" on one Inbox row. Same no-bump reasoning as [clearDuplicateLinksTo]. */
    @Query(
        """
        UPDATE transactions
        SET possibleDuplicateOfId = NULL
        WHERE id = :id AND isReviewed = 0 AND deletedAtEpochMs IS NULL AND possibleDuplicateOfId IS NOT NULL
        """
    )
    suspend fun clearPossibleDuplicate(id: String): Int

    @Query("UPDATE transactions SET possibleDuplicateOfId = NULL WHERE id = :id AND possibleDuplicateOfId IS NOT NULL")
    suspend fun clearImportedDuplicateFlag(id: String): Int

    /** Undo of [clearPossibleDuplicate]: only while the row is still unreviewed and the twin still live. */
    @Query(
        """
        UPDATE transactions
        SET possibleDuplicateOfId = :duplicateId
        WHERE id = :id AND isReviewed = 0 AND deletedAtEpochMs IS NULL AND possibleDuplicateOfId IS NULL
          AND EXISTS (SELECT 1 FROM transactions twin WHERE twin.id = :duplicateId AND twin.deletedAtEpochMs IS NULL)
        """
    )
    suspend fun restorePossibleDuplicate(id: String, duplicateId: String): Int

    @Query(
        """
        UPDATE transactions
        SET isReviewed = 1, deletedAtEpochMs = :deletedAt, updatedAtEpochMs = :deletedAt
        WHERE id = :id AND deletedAtEpochMs IS NULL
        """
    )
    suspend fun reject(id: String, deletedAt: Long): Int

    @Query(
        """
        UPDATE transactions
        SET isReviewed = 0, deletedAtEpochMs = NULL, updatedAtEpochMs = :updatedAt
        WHERE id = :id AND deletedAtEpochMs IS NOT NULL
        """
    )
    suspend fun restoreRejected(id: String, updatedAt: Long): Int

    @Query(
        """
        UPDATE transactions
        SET isReviewed = 1, deletedAtEpochMs = NULL, updatedAtEpochMs = :updatedAt
        WHERE id = :id AND deletedAtEpochMs IS NOT NULL AND :updatedAt > updatedAtEpochMs
        """
    )
    suspend fun restoreDeletedReviewed(id: String, updatedAt: Long): Int

    @Query(
        """
        UPDATE captured_alerts
        SET dismissedAtEpochMs = NULL
        WHERE id = :alertId AND dismissedAtEpochMs IS NOT NULL
        """
    )
    suspend fun undismissAlert(alertId: String): Int

    @Query(
        """
        UPDATE transactions
        SET isReviewed = 1, deletedAtEpochMs = :deletedAt, updatedAtEpochMs = :deletedAt
        WHERE accountId = :accountId AND deletedAtEpochMs IS NULL
        """
    )
    suspend fun rejectByAccountId(accountId: String, deletedAt: Long): Int

    @Query(
        """
        UPDATE captured_alerts
        SET dismissedAtEpochMs = :dismissedAt
        WHERE dismissedAtEpochMs IS NULL
          AND id IN (
            SELECT sourceAlertId FROM transactions WHERE accountId = :accountId
          )
        """
    )
    suspend fun dismissAlertsForAccount(accountId: String, dismissedAt: Long): Int

    @Query("SELECT * FROM captured_alerts WHERE fingerprint = :fingerprint LIMIT 1")
    suspend fun findAlertByFingerprint(fingerprint: String): CapturedAlertEntity?

    // ponytail: unindexed scan of captured_alerts by post time; add an index on
    // postedAtEpochMs if the table grows past a few thousand rows.
    @Query(
        """
        SELECT * FROM captured_alerts
        WHERE sourcePackage = :sourcePackage
          AND title = :title
          AND text = :text
          AND postedAtEpochMs BETWEEN :fromEpochMs AND :toEpochMs
        ORDER BY postedAtEpochMs
        LIMIT 1
        """
    )
    suspend fun findAlertRepost(
        sourcePackage: String,
        title: String,
        text: String,
        fromEpochMs: Long,
        toEpochMs: Long
    ): CapturedAlertEntity?

    @Query("SELECT * FROM captured_alerts WHERE id = :id LIMIT 1")
    suspend fun findAlertById(id: String): CapturedAlertEntity?

    @Query(
        """
        SELECT * FROM captured_alerts
        WHERE hasParsedTransaction = 0
          AND dismissedAtEpochMs IS NULL
        ORDER BY postedAtEpochMs ASC
        """
    )
    suspend fun listVisibleUnmatchedAlerts(): List<CapturedAlertEntity>

    @Query(
        """
        UPDATE captured_alerts
        SET hasParsedTransaction = 1,
            matchedPatternId = COALESCE(:matchedPatternId, matchedPatternId)
        WHERE id = :alertId
        """
    )
    suspend fun markAlertParsed(alertId: String, matchedPatternId: String?): Int

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun findTransactionById(id: String): TransactionEntity?

    @Query(
        """
        SELECT * FROM transactions
        WHERE sourceAlertId = :sourceAlertId
        LIMIT 1
        """
    )
    suspend fun findTransactionBySourceAlertId(sourceAlertId: String): TransactionEntity?

    @Query(
        """
        SELECT transactions.id AS id,
               transactions.sourceAlertId AS sourceAlertId,
               captured_alerts.notificationKey AS notificationKey,
               captured_alerts.sourcePackage AS sourcePackage,
               transactions.sourceBankCode AS sourceBankCode,
               transactions.type AS type,
               transactions.amountMinor AS amountMinor,
               transactions.currencyCode AS currencyCode,
               transactions.channel AS channel,
               transactions.instrumentType AS instrumentType,
               transactions.instrumentLastDigits AS instrumentLastDigits,
               transactions.merchantName AS merchantName,
               transactions.reference AS reference,
               transactions.availableBalanceMinor AS availableBalanceMinor,
               transactions.confidence AS confidence,
               transactions.occurredAtEpochMs AS occurredAtEpochMs,
               transactions.createdAtEpochMs AS createdAtEpochMs,
               transactions.updatedAtEpochMs AS updatedAtEpochMs,
               transactions.possibleDuplicateOfId AS possibleDuplicateOfId,
               transactions.accountId AS accountId,
               transactions.transferCounterpartyAccountId AS transferCounterpartyAccountId,
               transactions.isReviewed AS isReviewed,
               transactions.categoryId AS categoryId,
               transactions.note AS note,
               transactions.tagsJson AS tagsJson,
               transactions.isTimeUnknown AS isTimeUnknown,
               captured_alerts.parserVersion AS parserVersion,
               COALESCE(captured_alerts.normalizedText, captured_alerts.text) AS rawAlertText
        FROM transactions
        INNER JOIN captured_alerts ON captured_alerts.id = transactions.sourceAlertId
        WHERE transactions.deletedAtEpochMs IS NULL
          AND (transactions.isReviewed = 1 OR :includePending)
        ORDER BY transactions.occurredAtEpochMs ASC, transactions.createdAtEpochMs ASC
        """
    )
    suspend fun listTransactionsForExport(includePending: Boolean = false): List<TransactionExportRow>

    @Query(
        """
        SELECT transactions.id AS id,
               transactions.sourceBankCode AS sourceBankCode,
               transactions.type AS type,
               transactions.amountMinor AS amountMinor,
               transactions.currencyCode AS currencyCode,
               transactions.channel AS channel,
               transactions.instrumentType AS instrumentType,
               transactions.instrumentLastDigits AS instrumentLastDigits,
               transactions.merchantName AS merchantName,
               transactions.reference AS reference,
               transactions.availableBalanceMinor AS availableBalanceMinor,
               transactions.occurredAtEpochMs AS occurredAtEpochMs,
               transactions.createdAtEpochMs AS createdAtEpochMs,
               transactions.updatedAtEpochMs AS updatedAtEpochMs,
               transactions.deletedAtEpochMs AS deletedAtEpochMs,
               transactions.categoryId AS categoryId,
               transactions.accountId AS accountId,
               transactions.transferCounterpartyAccountId AS transferCounterpartyAccountId,
               transactions.possibleDuplicateOfId AS possibleDuplicateOfId,
               COALESCE(captured_alerts.normalizedText, captured_alerts.text) AS descriptionRaw,
               transactions.note AS note,
               transactions.tagsJson AS tagsJson,
               transactions.counterpartyId AS counterpartyId
        FROM transactions
        LEFT JOIN captured_alerts ON captured_alerts.id = transactions.sourceAlertId
        WHERE transactions.isReviewed = 1
          AND (
            transactions.updatedAtEpochMs > :afterUpdatedAtEpochMs
            OR (transactions.updatedAtEpochMs = :afterUpdatedAtEpochMs AND transactions.id > :afterId)
          )
        ORDER BY transactions.updatedAtEpochMs ASC, transactions.id ASC
        LIMIT :limit
        """
    )
    suspend fun listTransactionsForSync(
        afterUpdatedAtEpochMs: Long,
        afterId: String,
        limit: Int
    ): List<TransactionSyncRow>

    @Query(
        """
        UPDATE transactions
        SET categoryId = :categoryId, updatedAtEpochMs = :incomingUpdatedAtEpochMs
        WHERE id = :id
          AND isReviewed = 1
          AND deletedAtEpochMs IS NULL
          AND :incomingUpdatedAtEpochMs > updatedAtEpochMs
        """
    )
    suspend fun updateCategoryIfNewer(
        id: String,
        categoryId: String?,
        incomingUpdatedAtEpochMs: Long
    ): Int

    @Query(
        """
        UPDATE transactions
        SET note = :note,
            tagsJson = :tagsJson,
            updatedAtEpochMs = :incomingUpdatedAtEpochMs
        WHERE id = :id
          AND isReviewed = 1
          AND deletedAtEpochMs IS NULL
          AND :incomingUpdatedAtEpochMs > updatedAtEpochMs
        """
    )
    suspend fun updateAnnotationsIfNewer(
        id: String,
        note: String?,
        tagsJson: String?,
        incomingUpdatedAtEpochMs: Long
    ): Int

    @Query(
        """
        UPDATE transactions
        SET deletedAtEpochMs = :incomingUpdatedAtEpochMs,
            updatedAtEpochMs = :incomingUpdatedAtEpochMs,
            isReviewed = 1
        WHERE id = :id
          AND :incomingUpdatedAtEpochMs > updatedAtEpochMs
        """
    )
    suspend fun softDeleteIfNewer(id: String, incomingUpdatedAtEpochMs: Long): Int

    @Query(
        """
        SELECT id,
               notificationKey,
               sourcePackage,
               title,
               normalizedText,
               postedAtEpochMs,
               firstSeenAtEpochMs,
               lastSeenAtEpochMs,
               parserVersion
        FROM captured_alerts
        WHERE hasParsedTransaction = 0
          AND parserVersion != :noiseParserVersion
        ORDER BY postedAtEpochMs ASC, firstSeenAtEpochMs ASC
        """
    )
    suspend fun listUnmatchedAlertsForExport(noiseParserVersion: Int): List<UnmatchedAlertExportRow>

    @Query("SELECT COUNT(*) FROM captured_alerts")
    suspend fun countAlerts(): Int

    @Query("SELECT COUNT(*) FROM transactions WHERE deletedAtEpochMs IS NULL")
    suspend fun countActiveTransactions(): Int

    @Query(
        """
        SELECT t.id AS id, t.reference AS reference, t.type AS type, t.amountMinor AS amountMinor,
               t.accountId AS accountId, t.occurredAtEpochMs AS occurredAtEpochMs,
               a.sourcePackage AS sourcePackage
        FROM transactions t
        INNER JOIN captured_alerts a ON a.id = t.sourceAlertId
        WHERE t.deletedAtEpochMs IS NULL
          AND t.accountId = :accountId
          AND t.occurredAtEpochMs BETWEEN :fromEpochMs AND :toEpochMs
        """
    )
    suspend fun listReconcileCandidates(
        accountId: String,
        fromEpochMs: Long,
        toEpochMs: Long
    ): List<ReconcileCandidateRow>
}
