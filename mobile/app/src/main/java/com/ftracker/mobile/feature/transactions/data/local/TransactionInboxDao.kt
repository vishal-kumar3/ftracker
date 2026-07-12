package com.ftracker.mobile.feature.transactions.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionInboxDao {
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
        WHERE NOT EXISTS (
            SELECT 1 FROM transactions
            WHERE transactions.sourceAlertId = captured_alerts.id
              AND transactions.deletedAtEpochMs IS NOT NULL
        )
        ORDER BY postedAtEpochMs DESC
        """
    )
    fun observeInbox(): Flow<List<CapturedAlertWithTransaction>>

    @Query(
        """
        SELECT * FROM transactions
        WHERE deletedAtEpochMs IS NULL AND reference = :reference AND type = :type
        LIMIT 1
        """
    )
    suspend fun findByReference(reference: String, type: String): TransactionEntity?

    @Query(
        """
        SELECT * FROM transactions
        WHERE deletedAtEpochMs IS NULL
          AND amountMinor = :amountMinor
          AND type = :type
          AND occurredAtEpochMs BETWEEN :fromEpochMs AND :toEpochMs
        ORDER BY occurredAtEpochMs DESC
        LIMIT 1
        """
    )
    suspend fun findPossibleDuplicate(
        amountMinor: Long,
        type: String,
        fromEpochMs: Long,
        toEpochMs: Long
    ): TransactionEntity?

    @Query(
        """
        UPDATE transactions
        SET isReviewed = 1, updatedAtEpochMs = :updatedAt
        WHERE id = :id AND deletedAtEpochMs IS NULL
        """
    )
    suspend fun approve(id: String, updatedAt: Long)

    @Query(
        """
        UPDATE transactions
        SET amountMinor = :amountMinor,
            merchantName = :merchantName,
            type = :type,
            channel = :channel,
            instrumentLastDigits = :instrumentLastDigits,
            isReviewed = 1,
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
        updatedAt: Long
    )

    @Query(
        """
        UPDATE transactions
        SET isReviewed = 1, deletedAtEpochMs = :deletedAt, updatedAtEpochMs = :deletedAt
        WHERE id = :id AND deletedAtEpochMs IS NULL
        """
    )
    suspend fun reject(id: String, deletedAt: Long)

    @Query("SELECT * FROM captured_alerts WHERE fingerprint = :fingerprint LIMIT 1")
    suspend fun findAlertByFingerprint(fingerprint: String): CapturedAlertEntity?

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun findTransactionById(id: String): TransactionEntity?

    @Query("SELECT COUNT(*) FROM captured_alerts")
    suspend fun countAlerts(): Int

    @Query("SELECT COUNT(*) FROM transactions WHERE deletedAtEpochMs IS NULL")
    suspend fun countActiveTransactions(): Int
}
