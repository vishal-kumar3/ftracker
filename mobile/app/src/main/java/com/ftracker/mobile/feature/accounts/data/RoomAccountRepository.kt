package com.ftracker.mobile.feature.accounts.data

import androidx.room.withTransaction
import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.core.transactions.PaymentInstrumentType
import com.ftracker.mobile.feature.accounts.data.local.AccountDao
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.domain.AccountMatcher
import com.ftracker.mobile.feature.accounts.domain.AccountMetadataUpdate
import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import com.ftracker.mobile.feature.accounts.domain.AccountSyncItem
import com.ftracker.mobile.feature.accounts.domain.AccountSyncPage
import com.ftracker.mobile.feature.accounts.domain.StatementSyncItem
import com.ftracker.mobile.feature.accounts.domain.StatementSyncPage
import com.ftracker.mobile.feature.transactions.domain.SyncMutationResult
import com.ftracker.mobile.feature.transactions.domain.TransactionSyncCursor
import kotlinx.coroutines.flow.Flow
import java.time.Clock

class RoomAccountRepository(
    private val database: FtrackerDatabase,
    private val dao: AccountDao = database.accountDao(),
    private val clock: Clock = Clock.systemUTC()
) : AccountRepository {
    override fun observeAccounts(): Flow<List<AccountEntity>> {
        return dao.observeAccounts()
    }

    override suspend fun listActiveAccounts(): List<AccountEntity> {
        return dao.listActiveAccounts()
    }

    override suspend fun updateAccount(
        accountId: String,
        displayName: String,
        creditLimitMinor: Long?,
        rewardBaseBps: Int?,
        rewardCategoryJson: String?,
        colorHex: String?,
        isArchived: Boolean
    ): Unit {
        dao.updateAccountMetadata(
            id = accountId,
            displayName = displayName,
            creditLimitMinor = creditLimitMinor,
            rewardBaseBps = rewardBaseBps,
            rewardCategoryJson = rewardCategoryJson,
            colorHex = colorHex,
            isArchived = isArchived,
            updatedAt = clock.millis()
        )
    }

    override suspend fun updateAccountIfNewer(update: AccountMetadataUpdate): SyncMutationResult {
        val affectedRows: Int = dao.updateAccountIfNewer(
            id = update.accountId,
            displayName = update.displayName,
            creditLimitMinor = update.creditLimitMinor,
            rewardBaseBps = update.rewardBaseBps,
            rewardCategoryJson = update.rewardCategoryJson,
            colorHex = update.colorHex,
            isArchived = update.isArchived,
            incomingUpdatedAtEpochMs = update.updatedAtEpochMs
        )
        if (affectedRows > 0) {
            return SyncMutationResult.Applied(updatedAtEpochMs = update.updatedAtEpochMs)
        }
        val existing: AccountEntity = dao.findAccountById(update.accountId)
            ?: return SyncMutationResult.NotFound
        if (existing.deletedAtEpochMs != null) {
            return SyncMutationResult.NotReviewable
        }
        return SyncMutationResult.Conflict(currentUpdatedAtEpochMs = existing.updatedAtEpochMs)
    }

    override suspend fun listAccountsForSync(cursor: TransactionSyncCursor, limit: Int): AccountSyncPage {
        val rows = dao.listAccountsForSync(
            afterUpdatedAtEpochMs = cursor.updatedAtEpochMs,
            afterId = cursor.id,
            limit = limit
        )
        val items: List<AccountSyncItem> = rows.map { row ->
            AccountSyncItem(
                id = row.id,
                displayName = row.displayName,
                kind = row.kind,
                bankCode = row.bankCode,
                lastDigits = row.lastDigits,
                currencyCode = row.currencyCode,
                creditLimitMinor = row.creditLimitMinor,
                rewardBaseBps = row.rewardBaseBps,
                rewardCategoryJson = row.rewardCategoryJson,
                colorHex = row.colorHex,
                isArchived = row.isArchived,
                updatedAtEpochMs = row.updatedAtEpochMs,
                deletedAtEpochMs = row.deletedAtEpochMs
            )
        }
        val nextCursor: TransactionSyncCursor? = if (items.size < limit) {
            null
        } else {
            items.lastOrNull()?.let { lastItem ->
                TransactionSyncCursor(
                    updatedAtEpochMs = lastItem.updatedAtEpochMs,
                    id = lastItem.id
                )
            }
        }
        return AccountSyncPage(items = items, nextCursor = nextCursor)
    }

    override suspend fun listStatementsForSync(
        cursor: TransactionSyncCursor,
        limit: Int
    ): StatementSyncPage {
        val rows = dao.listStatementsForSync(
            afterUpdatedAtEpochMs = cursor.updatedAtEpochMs,
            afterId = cursor.id,
            limit = limit
        )
        val items: List<StatementSyncItem> = rows.map { row ->
            StatementSyncItem(
                id = row.id,
                accountId = row.accountId,
                totalDueMinor = row.totalDueMinor,
                minimumDueMinor = row.minimumDueMinor,
                dueDateEpochMs = row.dueDateEpochMs,
                statementDateEpochMs = row.statementDateEpochMs,
                paidMinor = row.paidMinor,
                status = row.status,
                updatedAtEpochMs = row.updatedAtEpochMs,
                deletedAtEpochMs = row.deletedAtEpochMs
            )
        }
        val nextCursor: TransactionSyncCursor? = if (items.size < limit) {
            null
        } else {
            items.lastOrNull()?.let { lastItem ->
                TransactionSyncCursor(
                    updatedAtEpochMs = lastItem.updatedAtEpochMs,
                    id = lastItem.id
                )
            }
        }
        return StatementSyncPage(items = items, nextCursor = nextCursor)
    }

    override suspend fun listOpenStatements(): List<CardStatementEntity> {
        return dao.listOpenStatements()
    }

    override suspend fun backfillAccountsFromTransactions(): Unit {
        database.withTransaction {
            val keys = dao.listUnlinkedInstrumentKeys()
            val existing: MutableList<AccountEntity> = dao.listActiveAccounts().toMutableList()
            val nowEpochMs: Long = clock.millis()
            for (key in keys) {
                val instrumentType: PaymentInstrumentType = runCatching {
                    PaymentInstrumentType.valueOf(key.instrumentType)
                }.getOrDefault(PaymentInstrumentType.UNKNOWN)
                val (account, isNew) = AccountMatcher.resolveOrCreate(
                    existing = existing,
                    bankCode = key.sourceBankCode,
                    instrumentType = instrumentType,
                    lastDigits = key.instrumentLastDigits,
                    nowEpochMs = nowEpochMs
                )
                if (isNew) {
                    dao.insertAccount(account)
                    existing.add(account)
                }
                dao.backfillAccountId(
                    accountId = account.id,
                    bankCode = key.sourceBankCode,
                    instrumentType = key.instrumentType,
                    lastDigits = key.instrumentLastDigits
                )
            }
        }
    }

    override suspend fun refreshOverdueStatuses(): Unit {
        val nowEpochMs: Long = clock.millis()
        dao.markOverdueStatements(nowEpochMs = nowEpochMs, updatedAt = nowEpochMs)
    }
}
