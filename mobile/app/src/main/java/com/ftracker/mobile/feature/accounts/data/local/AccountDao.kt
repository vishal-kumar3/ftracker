package com.ftracker.mobile.feature.accounts.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAccount(account: AccountEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertStatement(statement: CardStatementEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIdentifier(identifier: AccountIdentifierEntity): Long

    @Query("SELECT * FROM account_identifiers WHERE deletedAtEpochMs IS NULL")
    suspend fun listIdentifiers(): List<AccountIdentifierEntity>
    @Query("SELECT * FROM account_identifiers WHERE accountId = :accountId AND deletedAtEpochMs IS NULL")
    suspend fun listIdentifiers(accountId: String): List<AccountIdentifierEntity>
    @Query("UPDATE account_identifiers SET deletedAtEpochMs=:now, updatedAtEpochMs=:now WHERE id=:id")
    suspend fun softDeleteIdentifier(id: String, now: Long): Int
    @Query("UPDATE account_identifiers SET deletedAtEpochMs=NULL, updatedAtEpochMs=:now WHERE id=:id")
    suspend fun restoreIdentifier(id: String, now: Long): Int
    @Query("SELECT * FROM account_identifiers WHERE accountId=:accountId AND idType=:idType AND value=:value LIMIT 1")
    suspend fun findIdentifierAnyState(accountId: String, idType: String, value: String): AccountIdentifierEntity?
    @Query("UPDATE account_identifiers SET accountId=:accountId, source=:source, deletedAtEpochMs=NULL, updatedAtEpochMs=:now WHERE id=:id")
    suspend fun restoreAndRepointIdentifier(id: String, accountId: String, source: String, now: Long): Int

    @Query(
        """
        SELECT * FROM accounts
        WHERE deletedAtEpochMs IS NULL
        ORDER BY isApproved ASC, isArchived ASC, displayName ASC
        """
    )
    fun observeAccounts(): Flow<List<AccountEntity>>

    @Query(
        """
        SELECT * FROM accounts
        WHERE deletedAtEpochMs IS NULL
        ORDER BY isApproved ASC, isArchived ASC, displayName ASC
        """
    )
    suspend fun listActiveAccounts(): List<AccountEntity>

    // No updatedAtEpochMs bump: a cover style is cosmetic and must not beat a real edit from the dashboard.
    @Query("UPDATE accounts SET colorHex = :colorHex WHERE id = :id AND colorHex IS NULL")
    suspend fun fillMissingLook(id: String, colorHex: String)

    @Query("SELECT * FROM accounts WHERE deletedAtEpochMs IS NULL OR mergedIntoAccountId IS NOT NULL")
    suspend fun listCaptureIdentities(): List<AccountEntity>

    @Query("""SELECT MIN(a.periodEndEpochMs) FROM statement_summaries a JOIN statement_summaries b
        ON a.periodEndEpochMs = b.periodEndEpochMs WHERE a.accountId = :source AND b.accountId = :target""")
    suspend fun overlappingPeriod(source: String, target: String): Long?

    @Query("""UPDATE transactions SET accountId = CASE WHEN accountId = :source THEN :target ELSE accountId END,
        transferCounterpartyAccountId = CASE WHEN transferCounterpartyAccountId = :source THEN :target ELSE transferCounterpartyAccountId END,
        updatedAtEpochMs = MAX(updatedAtEpochMs + 1, :now) WHERE accountId = :source OR transferCounterpartyAccountId = :source""")
    suspend fun moveTransactions(source: String, target: String, now: Long)

    @Query("UPDATE card_statements SET accountId = :target, updatedAtEpochMs = MAX(updatedAtEpochMs + 1, :now) WHERE accountId = :source")
    suspend fun moveStatements(source: String, target: String, now: Long)

    @Query("UPDATE reward_entries SET accountId = :target, updatedAtEpochMs = MAX(updatedAtEpochMs + 1, :now) WHERE accountId = :source")
    suspend fun moveRewards(source: String, target: String, now: Long)

    @Query("UPDATE statement_summaries SET accountId = :target, updatedAtEpochMs = MAX(updatedAtEpochMs + 1, :now) WHERE accountId = :source")
    suspend fun moveSummaries(source: String, target: String, now: Long)

    @Query("""UPDATE accounts SET mergedIntoAccountId = :target, deletedAtEpochMs = :now,
        updatedAtEpochMs = MAX(updatedAtEpochMs + 1, :now) WHERE id = :source""")
    suspend fun markMerged(source: String, target: String, now: Long)

    @Query("SELECT * FROM accounts WHERE id = :id LIMIT 1")
    suspend fun findAccountById(id: String): AccountEntity?

    @Query(
        """
        SELECT * FROM accounts
        WHERE deletedAtEpochMs IS NULL
          AND kind = :kind
          AND bankCode IS :bankCode
          AND lastDigits IS :lastDigits
        LIMIT 1
        """
    )
    suspend fun findByMatchKey(kind: String, bankCode: String?, lastDigits: String?): AccountEntity?

    @Query(
        """
        SELECT * FROM accounts
        WHERE kind = :kind
          AND bankCode IS :bankCode
          AND lastDigits IS :lastDigits
        LIMIT 1
        """
    )
    suspend fun findAccountByMatchKey(kind: String, bankCode: String?, lastDigits: String?): AccountEntity?

    @Query(
        """
        UPDATE accounts
        SET deletedAtEpochMs = NULL,
            isApproved = CASE WHEN creditLimitMinor > 0 THEN 1 ELSE 0 END,
            updatedAtEpochMs = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun reviveAccount(id: String, updatedAt: Long): Int

    @Query(
        """
        UPDATE OR IGNORE accounts
        SET kind = :kind,
            displayName = :displayName,
            lastDigits = :lastDigits,
            updatedAtEpochMs = :updatedAt
        WHERE id = :id AND deletedAtEpochMs IS NULL
        """
    )
    suspend fun updateAccountKind(
        id: String,
        kind: String,
        displayName: String,
        lastDigits: String?,
        updatedAt: Long
    ): Int

    @Query(
        """
        UPDATE accounts
        SET displayName = :displayName,
            kind = :kind,
            bankCode = :bankCode,
            lastDigits = :lastDigits,
            creditLimitMinor = :creditLimitMinor,
            rewardBaseBps = :rewardBaseBps,
            rewardCategoryJson = :rewardCategoryJson,
            colorHex = :colorHex,
            statementDay = :statementDay,
            isArchived = :isArchived,
            isApproved = :isApproved,
            updatedAtEpochMs = :updatedAt
        WHERE id = :id AND deletedAtEpochMs IS NULL
        """
    )
    suspend fun updateAccountMetadata(
        id: String,
        displayName: String,
        kind: String,
        bankCode: String?,
        lastDigits: String?,
        creditLimitMinor: Long?,
        rewardBaseBps: Int?,
        rewardCategoryJson: String?,
        colorHex: String?,
        statementDay: Int?,
        isArchived: Boolean,
        isApproved: Boolean,
        updatedAt: Long
    ): Int

    @Query(
        """
        UPDATE accounts
        SET displayName = :displayName,
            kind = :kind,
            bankCode = :bankCode,
            lastDigits = :lastDigits,
            creditLimitMinor = :creditLimitMinor,
            rewardBaseBps = :rewardBaseBps,
            rewardCategoryJson = :rewardCategoryJson,
            colorHex = :colorHex,
            statementDay = :statementDay,
            isArchived = :isArchived,
            isApproved = :isApproved,
            updatedAtEpochMs = :incomingUpdatedAtEpochMs
        WHERE id = :id
          AND deletedAtEpochMs IS NULL
          AND :incomingUpdatedAtEpochMs > updatedAtEpochMs
        """
    )
    suspend fun updateAccountIfNewer(
        id: String,
        displayName: String,
        kind: String,
        bankCode: String?,
        lastDigits: String?,
        creditLimitMinor: Long?,
        rewardBaseBps: Int?,
        rewardCategoryJson: String?,
        colorHex: String?,
        statementDay: Int?,
        isArchived: Boolean,
        isApproved: Boolean,
        incomingUpdatedAtEpochMs: Long
    ): Int

    @Query(
        """
        UPDATE accounts
        SET isApproved = 1, updatedAtEpochMs = :updatedAt
        WHERE id = :id AND deletedAtEpochMs IS NULL AND isApproved = 0
        """
    )
    suspend fun markAccountApproved(id: String, updatedAt: Long): Int

    @Query(
        """
        UPDATE accounts
        SET creditLimitMinor = :creditLimitMinor, updatedAtEpochMs = :updatedAt
        WHERE id = :id AND deletedAtEpochMs IS NULL
        """
    )
    suspend fun updateCreditLimit(id: String, creditLimitMinor: Long, updatedAt: Long): Int

    @Query(
        """
        UPDATE accounts
        SET deletedAtEpochMs = :deletedAt, updatedAtEpochMs = :deletedAt
        WHERE id = :id AND deletedAtEpochMs IS NULL
        """
    )
    suspend fun softDeleteAccount(id: String, deletedAt: Long): Int

    @Query(
        """
        UPDATE accounts
        SET deletedAtEpochMs = :incomingUpdatedAtEpochMs,
            updatedAtEpochMs = :incomingUpdatedAtEpochMs
        WHERE id = :id
          AND deletedAtEpochMs IS NULL
          AND :incomingUpdatedAtEpochMs > updatedAtEpochMs
        """
    )
    suspend fun softDeleteAccountIfNewer(id: String, incomingUpdatedAtEpochMs: Long): Int

    @Query(
        """
        SELECT id,
               displayName,
               kind,
               bankCode,
               lastDigits,
               currencyCode,
               creditLimitMinor,
               rewardBaseBps,
               rewardCategoryJson,
               colorHex,
               isArchived,
               isApproved,
               updatedAtEpochMs,
               deletedAtEpochMs,
               statementDay,
               pointValueMilliRupees,
               utilizationTargetPercent
        FROM accounts
        WHERE updatedAtEpochMs > :afterUpdatedAtEpochMs
           OR (updatedAtEpochMs = :afterUpdatedAtEpochMs AND id > :afterId)
        ORDER BY updatedAtEpochMs ASC, id ASC
        LIMIT :limit
        """
    )
    suspend fun listAccountsForSync(
        afterUpdatedAtEpochMs: Long,
        afterId: String,
        limit: Int
    ): List<AccountSyncRow>

    @Query(
        """
        SELECT * FROM card_statements
        WHERE deletedAtEpochMs IS NULL AND accountId = :accountId
        ORDER BY dueDateEpochMs DESC
        """
    )
    fun observeStatementsForAccount(accountId: String): Flow<List<CardStatementEntity>>

    @Query(
        """
        SELECT * FROM card_statements
        WHERE deletedAtEpochMs IS NULL
        ORDER BY dueDateEpochMs ASC
        """
    )
    fun observeStatements(): Flow<List<CardStatementEntity>>

    @Query(
        """
        SELECT * FROM card_statements
        WHERE deletedAtEpochMs IS NULL
        ORDER BY dueDateEpochMs ASC, createdAtEpochMs ASC
        """
    )
    suspend fun listActiveStatementsForExport(): List<CardStatementEntity>

    @Query("SELECT * FROM card_statements WHERE id = :id LIMIT 1")
    suspend fun findStatementById(id: String): CardStatementEntity?

    /** Includes tombstones so a bill the user deleted is not re-created by a repost. */
    @Query(
        """
        SELECT COUNT(*) FROM card_statements
        WHERE accountId = :accountId
          AND totalDueMinor = :totalDueMinor
          AND dueDateEpochMs >= :dueFromEpochMs
          AND dueDateEpochMs <= :dueToEpochMs
        """
    )
    suspend fun countStatementsForBill(
        accountId: String,
        totalDueMinor: Long,
        dueFromEpochMs: Long,
        dueToEpochMs: Long
    ): Int

    @Query(
        """
        SELECT * FROM card_statements
        WHERE deletedAtEpochMs IS NULL
          AND accountId = :accountId
          AND status IN ('OPEN', 'PARTIAL', 'OVERDUE')
        ORDER BY dueDateEpochMs ASC
        LIMIT 1
        """
    )
    suspend fun findOpenStatement(accountId: String): CardStatementEntity?

    @Query("SELECT * FROM card_statements WHERE deletedAtEpochMs IS NULL AND accountId = :accountId")
    suspend fun listActiveStatementsForAccount(accountId: String): List<CardStatementEntity>

    @Query(
        """
        SELECT * FROM statement_payments
        WHERE statementId IN (SELECT id FROM card_statements WHERE accountId = :accountId)
        """
    )
    suspend fun listStatementPaymentsForAccount(accountId: String): List<StatementPaymentEntity>

    @Query(
        """
        DELETE FROM statement_payments
        WHERE statementId IN (SELECT id FROM card_statements WHERE accountId = :accountId)
        """
    )
    suspend fun deleteStatementPaymentsForAccount(accountId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStatementPayments(links: List<StatementPaymentEntity>): Unit

    @Query(
        """
        SELECT * FROM statement_hand_payments
        WHERE statementId IN (SELECT id FROM card_statements WHERE accountId = :accountId)
        """
    )
    suspend fun listHandPaymentsForAccount(accountId: String): List<StatementHandPaymentEntity>

    @Query("SELECT * FROM statement_hand_payments WHERE statementId = :statementId")
    suspend fun listHandPayments(statementId: String): List<StatementHandPaymentEntity>

    @Query("SELECT * FROM statement_hand_payments")
    fun observeHandPayments(): kotlinx.coroutines.flow.Flow<List<StatementHandPaymentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHandPayment(payment: StatementHandPaymentEntity): Unit

    @Query("DELETE FROM statement_hand_payments WHERE id = :id")
    suspend fun deleteHandPayment(id: String): Int

    @Query("DELETE FROM statement_hand_payments WHERE statementId = :statementId")
    suspend fun deleteHandPayments(statementId: String): Int

    /** What linked repayments cover per statement; equal to its paid amount means "paid" was detected, not marked. */
    @Query("SELECT statementId, SUM(amountMinor) AS linkedMinor FROM statement_payments GROUP BY statementId")
    fun observeLinkedStatementSums(): kotlinx.coroutines.flow.Flow<List<LinkedStatementSum>>

    @Query("SELECT COALESCE(SUM(amountMinor), 0) FROM statement_payments WHERE statementId = :statementId")
    suspend fun sumStatementPayments(statementId: String): Long

    @Query(
        """
        UPDATE card_statements
        SET paidMinor = :paidMinor,
            status = :status,
            updatedAtEpochMs = :updatedAt
        WHERE id = :id AND deletedAtEpochMs IS NULL
        """
    )
    suspend fun updateStatementPayment(id: String, paidMinor: Long, status: String, updatedAt: Long): Int

    @Query(
        """
        UPDATE card_statements
        SET paidMinor = :paidMinor,
            status = :status,
            updatedAtEpochMs = :incomingUpdatedAtEpochMs
        WHERE id = :id
          AND deletedAtEpochMs IS NULL
          AND updatedAtEpochMs < :incomingUpdatedAtEpochMs
        """
    )
    suspend fun updateStatementPaymentIfNewer(
        id: String,
        paidMinor: Long,
        status: String,
        incomingUpdatedAtEpochMs: Long
    ): Int

    @Query(
        """
        UPDATE card_statements
        SET status = 'OVERDUE', updatedAtEpochMs = :updatedAt
        WHERE deletedAtEpochMs IS NULL
          AND status IN ('OPEN', 'PARTIAL')
          AND dueDateEpochMs < :nowEpochMs
          AND paidMinor < totalDueMinor
        """
    )
    suspend fun markOverdueStatements(nowEpochMs: Long, updatedAt: Long): Int

    @Query(
        """
        SELECT id,
               accountId,
               totalDueMinor,
               minimumDueMinor,
               dueDateEpochMs,
               statementDateEpochMs,
               paidMinor,
               status,
               updatedAtEpochMs,
               deletedAtEpochMs
        FROM card_statements
        WHERE updatedAtEpochMs > :afterUpdatedAtEpochMs
           OR (updatedAtEpochMs = :afterUpdatedAtEpochMs AND id > :afterId)
        ORDER BY updatedAtEpochMs ASC, id ASC
        LIMIT :limit
        """
    )
    suspend fun listStatementsForSync(
        afterUpdatedAtEpochMs: Long,
        afterId: String,
        limit: Int
    ): List<StatementSyncRow>

    @Query(
        """
        SELECT DISTINCT sourceBankCode, instrumentType, instrumentLastDigits
        FROM transactions
        WHERE accountId IS NULL
          AND instrumentLastDigits IS NOT NULL
        """
    )
    suspend fun listUnlinkedInstrumentKeys(): List<UnlinkedInstrumentRow>

    @Query(
        """
        UPDATE transactions
        SET accountId = :accountId
        WHERE accountId IS NULL
          AND instrumentLastDigits IS :lastDigits
          AND ((:bankCode IS NULL AND sourceBankCode IS NULL) OR sourceBankCode = :bankCode)
          AND instrumentType = :instrumentType
        """
    )
    suspend fun backfillAccountId(
        accountId: String,
        bankCode: String?,
        instrumentType: String,
        lastDigits: String
    ): Int

    @Query(
        """
        SELECT * FROM card_statements
        WHERE deletedAtEpochMs IS NULL
          AND status IN ('OPEN', 'PARTIAL', 'OVERDUE')
        ORDER BY dueDateEpochMs ASC
        """
    )
    suspend fun listOpenStatements(): List<CardStatementEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRewardEntry(entry: RewardEntryEntity): Long

    @Query("SELECT * FROM reward_entries WHERE deletedAtEpochMs IS NULL ORDER BY occurredAtEpochMs DESC")
    fun observeRewardEntries(): Flow<List<RewardEntryEntity>>

    @Query("SELECT * FROM reward_entries WHERE updatedAtEpochMs > :afterUpdatedAtEpochMs ORDER BY updatedAtEpochMs ASC")
    suspend fun listRewardEntriesForSync(afterUpdatedAtEpochMs: Long): List<RewardEntryEntity>

    @Query("UPDATE reward_entries SET deletedAtEpochMs = :now, updatedAtEpochMs = :now WHERE id = :id AND deletedAtEpochMs IS NULL")
    suspend fun softDeleteRewardEntry(id: String, now: Long): Int

    @Query("UPDATE reward_entries SET deletedAtEpochMs = NULL, updatedAtEpochMs = :now WHERE id = :id AND deletedAtEpochMs IS NOT NULL")
    suspend fun restoreRewardEntry(id: String, now: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStatementSummary(summary: StatementSummaryEntity): Long

    @Query("SELECT * FROM statement_summaries WHERE accountId = :accountId AND periodEndEpochMs = :periodEndEpochMs LIMIT 1")
    suspend fun findStatementSummary(accountId: String, periodEndEpochMs: Long): StatementSummaryEntity?

    @Query("SELECT * FROM statement_summaries ORDER BY periodEndEpochMs DESC")
    fun observeStatementSummaries(): Flow<List<StatementSummaryEntity>>

    @Query("SELECT * FROM statement_summaries ORDER BY updatedAtEpochMs ASC")
    suspend fun listStatementSummaries(): List<StatementSummaryEntity>

    @Query("UPDATE accounts SET pointValueMilliRupees = :value, updatedAtEpochMs = :now WHERE id = :id AND deletedAtEpochMs IS NULL AND kind = 'CREDIT_CARD'")
    suspend fun setPointValue(id: String, value: Int?, now: Long): Int

    @Query("UPDATE accounts SET utilizationTargetPercent = :percent, updatedAtEpochMs = :now WHERE id = :id AND deletedAtEpochMs IS NULL AND kind = 'CREDIT_CARD'")
    suspend fun setUtilizationTarget(id: String, percent: Int, now: Long): Int

    @Query("UPDATE accounts SET isOwnAccount = :isOwn, updatedAtEpochMs = :now WHERE id = :id AND deletedAtEpochMs IS NULL")
    suspend fun setOwnAccount(id: String, isOwn: Boolean, now: Long): Int
}

data class LinkedStatementSum(val statementId: String, val linkedMinor: Long)

data class AccountSyncRow(
    val id: String,
    val displayName: String,
    val kind: String,
    val bankCode: String?,
    val lastDigits: String?,
    val currencyCode: String,
    val creditLimitMinor: Long?,
    val rewardBaseBps: Int?,
    val rewardCategoryJson: String?,
    val colorHex: String?,
    val isArchived: Boolean,
    val isApproved: Boolean,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?,
    val statementDay: Int?,
    val pointValueMilliRupees: Int?,
    val utilizationTargetPercent: Int = UtilizationTarget.DEFAULT_PERCENT
)

data class StatementSyncRow(
    val id: String,
    val accountId: String,
    val totalDueMinor: Long,
    val minimumDueMinor: Long?,
    val dueDateEpochMs: Long,
    val statementDateEpochMs: Long?,
    val paidMinor: Long,
    val status: String,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?
)

data class UnlinkedInstrumentRow(
    val sourceBankCode: String?,
    val instrumentType: String,
    val instrumentLastDigits: String
)
