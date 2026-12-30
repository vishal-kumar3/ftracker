package com.ftracker.mobile.feature.pickers.data

import androidx.room.Dao
import androidx.room.Query
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import kotlinx.coroutines.flow.Flow

data class AccountPickerRow(
    val id: String,
    val displayName: String,
    val lastDigits: String?,
    val usageCount: Int,
    val lastUsedAt: Long?,
    val identifierValues: String?
)

data class MerchantPickerRow(
    val id: String?,
    val label: String,
    val usageCount: Int,
    val lastUsedAt: Long?,
    val source: String
)

data class CounterpartyPickerRow(
    val id: String,
    val label: String,
    val kind: String,
    val usageCount: Int,
    val lastUsedAt: Long?,
    val vpaCount: Int
)

data class UnlinkedVpaPickerRow(
    val vpa: String,
    val alertCount: Int,
    val lastSeenAt: Long,
    val merchantName: String?
)

@Dao
interface PickerDao {
    @Query("""
        SELECT a.id AS id, a.displayName AS displayName, a.lastDigits AS lastDigits,
               COUNT(t.id) AS usageCount, MAX(t.occurredAtEpochMs) AS lastUsedAt,
               (SELECT group_concat(value, '|') FROM account_identifiers i
                WHERE i.accountId=a.id AND i.deletedAtEpochMs IS NULL) AS identifierValues
        FROM accounts a
        LEFT JOIN transactions t ON t.accountId=a.id AND t.isReviewed=1 AND t.deletedAtEpochMs IS NULL
        WHERE a.isArchived=0 AND a.deletedAtEpochMs IS NULL
        GROUP BY a.id
    """)
    suspend fun listAccounts(): List<AccountPickerRow>

    @Query("""
        SELECT NULL AS id, MAX(TRIM(t.merchantName)) AS label,
               COUNT(t.id) AS usageCount, MAX(t.occurredAtEpochMs) AS lastUsedAt,
               'TRANSACTION' AS source
        FROM transactions t
        WHERE t.isReviewed=1 AND t.deletedAtEpochMs IS NULL
          AND t.merchantName IS NOT NULL AND TRIM(t.merchantName) != ''
        GROUP BY LOWER(TRIM(t.merchantName))
        UNION ALL
        SELECT c.id AS id, TRIM(c.displayName) AS label,
               0 AS usageCount, NULL AS lastUsedAt, 'COUNTERPARTY' AS source
        FROM counterparties c
        WHERE c.deletedAtEpochMs IS NULL AND c.kind != 'OWN_ACCOUNT'
          AND c.displayName IS NOT NULL AND TRIM(c.displayName) != ''
    """)
    suspend fun listMerchants(): List<MerchantPickerRow>

    @Query("""
        SELECT c.id AS id, TRIM(c.displayName) AS label, c.kind AS kind,
               COUNT(t.id) AS usageCount, MAX(t.occurredAtEpochMs) AS lastUsedAt,
               (SELECT COUNT(*) FROM counterparty_identifiers i
                WHERE i.counterpartyId = c.id AND i.deletedAtEpochMs IS NULL
                  AND i.idType = 'VPA') AS vpaCount
        FROM counterparties c
        LEFT JOIN transactions t ON t.counterpartyId = c.id
          AND t.isReviewed = 1 AND t.deletedAtEpochMs IS NULL
        WHERE c.deletedAtEpochMs IS NULL AND c.kind != 'OWN_ACCOUNT'
          AND c.displayName IS NOT NULL AND TRIM(c.displayName) != ''
        GROUP BY c.id
    """)
    suspend fun listCounterparties(): List<CounterpartyPickerRow>

    @Query("""
        SELECT * FROM transactions
        WHERE occurredAtEpochMs >= :startEpochMs AND occurredAtEpochMs < :endEpochMs
    """)
    fun observeTransactionsForPeriod(startEpochMs: Long, endEpochMs: Long): Flow<List<TransactionEntity>>

    @Query("""
        SELECT LOWER(TRIM(f.payeeVpa)) AS vpa, COUNT(t.id) AS alertCount,
               MAX(t.occurredAtEpochMs) AS lastSeenAt, MAX(t.merchantName) AS merchantName
        FROM transaction_facts f
        INNER JOIN transactions t ON t.sourceAlertId = f.sourceAlertId
        WHERE t.isReviewed = 0 AND t.deletedAtEpochMs IS NULL AND t.counterpartyId IS NULL
          AND f.payeeVpa IS NOT NULL AND TRIM(f.payeeVpa) != ''
          AND NOT EXISTS (
              SELECT 1 FROM counterparty_identifiers i
              WHERE i.idType = 'VPA' AND i.deletedAtEpochMs IS NULL
                AND LOWER(TRIM(i.normalizedValue)) = LOWER(TRIM(f.payeeVpa))
          )
        GROUP BY LOWER(TRIM(f.payeeVpa))
        ORDER BY alertCount DESC, lastSeenAt DESC
    """)
    suspend fun listUnlinkedVpas(): List<UnlinkedVpaPickerRow>
}
