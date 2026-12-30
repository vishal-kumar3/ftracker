package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.SyncMutationResult
import com.ftracker.mobile.feature.transactions.domain.TransactionSyncCursor
import com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity
import com.ftracker.mobile.feature.accounts.data.local.AccountIdentifierEntity
import com.ftracker.mobile.feature.accounts.data.local.StatementSummaryEntity
import kotlinx.coroutines.flow.Flow

data class AccountSyncItem(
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
    val statementDay: Int? = null,
    val pointValueMilliRupees: Int? = null,
    val utilizationTargetPercent: Int = 30
)

data class AccountSyncPage(
    val items: List<AccountSyncItem>,
    val nextCursor: TransactionSyncCursor?
)

data class StatementSyncItem(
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

data class StatementSyncPage(
    val items: List<StatementSyncItem>,
    val nextCursor: TransactionSyncCursor?
)

data class AccountMetadataUpdate(
    val accountId: String,
    val displayName: String,
    val kind: String? = null,
    val bankCode: String? = null,
    val lastDigits: String? = null,
    val creditLimitMinor: Long?,
    val rewardBaseBps: Int?,
    val rewardCategoryJson: String?,
    val colorHex: String?,
    val isArchived: Boolean,
    val isApproved: Boolean,
    val updatedAtEpochMs: Long,
    /** [AccountStatementDay.UNCHANGED] keeps the stored day; null clears it. */
    val statementDay: Int? = AccountStatementDay.UNCHANGED
)

data class AccountCreateRequest(
    val id: String,
    val displayName: String,
    val kind: String,
    val bankCode: String,
    val lastDigits: String,
    val currencyCode: String = "INR",
    val creditLimitMinor: Long? = null,
    val rewardBaseBps: Int? = null,
    val isApproved: Boolean = true,
    val statementDay: Int? = null,
    val colorHex: String? = null
)

data class StatementPaymentUpdate(
    val statementId: String,
    val paidMinor: Long,
    val status: String,
    val updatedAtEpochMs: Long,
    /** Set by [AccountRepository.recordStatementPayment] so undo withdraws that record. */
    val handPaymentId: String? = null
)

sealed interface CardMergeResult {
    data object Merged : CardMergeResult
    data object Ineligible : CardMergeResult
    data class Overlap(val periodEndEpochMs: Long) : CardMergeResult
}

interface AccountRepository {
    suspend fun listIdentifiers(accountId: String): List<AccountIdentifierEntity> = emptyList()
    suspend fun addIssuerAlias(accountId: String, bankCode: String, digits: String): Boolean = false
    suspend fun softDeleteIdentifier(id: String): Boolean = false
    suspend fun restoreIdentifier(id: String): Boolean = false
    fun observeAccounts(): Flow<List<AccountEntity>>
    fun observeStatements(): Flow<List<CardStatementEntity>>

    /** Statement id → what linked repayments cover. Default empty keeps simple fakes working. */
    fun observeLinkedStatementSums(): Flow<Map<String, Long>> = kotlinx.coroutines.flow.flowOf(emptyMap())
    fun observeHandPayments(): Flow<List<HandPayment>> = kotlinx.coroutines.flow.flowOf(emptyList())
    fun observeActiveTransactions(): Flow<List<TransactionEntity>>
    suspend fun listActiveAccounts(): List<AccountEntity>
    suspend fun createAccount(request: AccountCreateRequest): SyncMutationResult

    /** Phone edit. Keeps rewardCategoryJson and colorHex: phone screens never edit them. */
    suspend fun updateAccount(
        accountId: String,
        displayName: String,
        kind: String? = null,
        bankCode: String? = null,
        lastDigits: String? = null,
        creditLimitMinor: Long?,
        rewardBaseBps: Int?,
        isArchived: Boolean,
        isApproved: Boolean,
        statementDay: Int? = AccountStatementDay.UNCHANGED
    ): Boolean
    suspend fun updateAccount(
        accountId: String,
        displayName: String,
        kind: String? = null,
        bankCode: String? = null,
        lastDigits: String? = null,
        creditLimitMinor: Long?,
        rewardBaseBps: Int?,
        isArchived: Boolean,
        isApproved: Boolean,
        statementDay: Int? = AccountStatementDay.UNCHANGED,
        colorHex: String? = null
    ): Boolean = updateAccount(
        accountId = accountId,
        displayName = displayName,
        kind = kind,
        bankCode = bankCode,
        lastDigits = lastDigits,
        creditLimitMinor = creditLimitMinor,
        rewardBaseBps = rewardBaseBps,
        isArchived = isArchived,
        isApproved = isApproved,
        statementDay = statementDay
    )
    suspend fun recordStatementPayment(statementId: String, amountMinor: Long): StatementPaymentUpdate? = null
    suspend fun restoreStatementPayment(previous: StatementPaymentUpdate): Unit = Unit
    suspend fun updateAccountIfNewer(update: AccountMetadataUpdate): SyncMutationResult
    suspend fun mergeCard(source: String, target: String): CardMergeResult
    suspend fun rejectAccount(accountId: String): Unit
    suspend fun rejectAccountIfNewer(accountId: String, updatedAtEpochMs: Long): SyncMutationResult
    /** Returns what the statement held before, for undo; null if there is nothing to mark. */
    suspend fun markStatementPaid(statementId: String): StatementPaymentUpdate?
    suspend fun reopenStatement(statementId: String): Unit
    suspend fun updateStatementPaymentIfNewer(update: StatementPaymentUpdate): SyncMutationResult
    suspend fun listAccountsForSync(cursor: TransactionSyncCursor, limit: Int): AccountSyncPage
    suspend fun listStatementsForSync(cursor: TransactionSyncCursor, limit: Int): StatementSyncPage
    suspend fun listOpenStatements(): List<CardStatementEntity>
    suspend fun backfillAccountsFromTransactions(): Unit
    suspend fun refreshOverdueStatuses(): Unit
    fun observeRewardEntries(): Flow<List<RewardEntryEntity>>
    suspend fun listRewardEntriesForSync(afterUpdatedAtEpochMs: Long): List<RewardEntryEntity>
    /** Null [pointValueMilliRupees] clears the value; must be null or 1..100000 (up to ₹100 a point). */
    suspend fun setPointValue(accountId: String, pointValueMilliRupees: Int?): Boolean

    /** False keeps money moved to or from this account counted as spend/income, never as an own transfer. */
    suspend fun setOwnAccount(accountId: String, isOwn: Boolean): Boolean = false

    /** 0 turns the cue off; otherwise 1..100. Credit cards only. */
    suspend fun setUtilizationTarget(accountId: String, percent: Int): Boolean = false
    suspend fun addRewardEntry(accountId: String, kind: String, points: Long, occurredAtEpochMs: Long, note: String?): RewardEntryEntity?
    suspend fun deleteRewardEntry(id: String): Boolean
    /** Undo for [deleteRewardEntry]: clears the tombstone with a newer updatedAt. */
    suspend fun restoreRewardEntry(id: String): Boolean
    fun observeStatementSummaries(): Flow<List<StatementSummaryEntity>>
    /** All statement summaries (no tombstones: a re-import updates a row in place). */
    suspend fun listStatementSummaries(): List<StatementSummaryEntity>
}
