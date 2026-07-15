package com.ftracker.mobile.feature.accounts.data

import androidx.room.withTransaction
import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.core.transactions.PaymentInstrumentType
import com.ftracker.mobile.feature.accounts.data.local.AccountDao
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.domain.AccountCreateRequest
import com.ftracker.mobile.feature.accounts.domain.AccountMatcher
import com.ftracker.mobile.feature.accounts.domain.AccountMetadataUpdate
import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import com.ftracker.mobile.feature.accounts.domain.AccountResolveResult
import com.ftracker.mobile.feature.accounts.domain.AccountSyncItem
import com.ftracker.mobile.feature.accounts.domain.AccountSyncPage
import com.ftracker.mobile.feature.accounts.domain.StatementPaymentUpdate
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

    override fun observeStatements(): Flow<List<CardStatementEntity>> {
        return dao.observeStatements()
    }

    override suspend fun listActiveAccounts(): List<AccountEntity> {
        return dao.listActiveAccounts()
    }

    override suspend fun createAccount(request: AccountCreateRequest): SyncMutationResult {
        require(request.displayName.isNotBlank()) { "displayName must not be blank" }
        require(request.bankCode.isNotBlank()) { "bankCode must not be blank" }
        require(request.lastDigits.matches(LAST_DIGITS_PATTERN)) { "lastDigits must be 3-6 digits" }
        require(request.kind in ALLOWED_KINDS) { "kind must be CREDIT_CARD, DEBIT_CARD, or BANK" }
        val existingById: AccountEntity? = dao.findAccountById(request.id)
        if (existingById != null) {
            return SyncMutationResult.Conflict(currentUpdatedAtEpochMs = existingById.updatedAtEpochMs)
        }
        val existingByKey: AccountEntity? = dao.findByMatchKey(
            kind = request.kind,
            bankCode = request.bankCode,
            lastDigits = request.lastDigits
        )
        if (existingByKey != null) {
            return SyncMutationResult.Conflict(currentUpdatedAtEpochMs = existingByKey.updatedAtEpochMs)
        }
        val nowEpochMs: Long = clock.millis()
        val inserted: Long = dao.insertAccount(
            AccountEntity(
                id = request.id,
                displayName = request.displayName.trim(),
                kind = request.kind,
                bankCode = request.bankCode.trim().uppercase(),
                lastDigits = request.lastDigits.trim(),
                currencyCode = request.currencyCode,
                creditLimitMinor = request.creditLimitMinor,
                rewardBaseBps = request.rewardBaseBps,
                rewardCategoryJson = null,
                colorHex = null,
                isArchived = false,
                isApproved = request.isApproved,
                createdAtEpochMs = nowEpochMs,
                updatedAtEpochMs = nowEpochMs,
                deletedAtEpochMs = null
            )
        )
        if (inserted == -1L) {
            val conflict: AccountEntity = dao.findAccountById(request.id)
                ?: dao.findByMatchKey(request.kind, request.bankCode, request.lastDigits)
                ?: return SyncMutationResult.Conflict(currentUpdatedAtEpochMs = nowEpochMs)
            return SyncMutationResult.Conflict(currentUpdatedAtEpochMs = conflict.updatedAtEpochMs)
        }
        return SyncMutationResult.Applied(updatedAtEpochMs = nowEpochMs)
    }

    override suspend fun updateAccount(
        accountId: String,
        displayName: String,
        creditLimitMinor: Long?,
        rewardBaseBps: Int?,
        rewardCategoryJson: String?,
        colorHex: String?,
        isArchived: Boolean,
        isApproved: Boolean
    ): Unit {
        dao.updateAccountMetadata(
            id = accountId,
            displayName = displayName,
            creditLimitMinor = creditLimitMinor,
            rewardBaseBps = rewardBaseBps,
            rewardCategoryJson = rewardCategoryJson,
            colorHex = colorHex,
            isArchived = isArchived,
            isApproved = isApproved,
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
            isApproved = update.isApproved,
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

    override suspend fun rejectAccount(accountId: String): Unit {
        dao.softDeleteAccount(id = accountId, deletedAt = clock.millis())
    }

    override suspend fun rejectAccountIfNewer(
        accountId: String,
        updatedAtEpochMs: Long
    ): SyncMutationResult {
        val affectedRows: Int = dao.softDeleteAccountIfNewer(
            id = accountId,
            incomingUpdatedAtEpochMs = updatedAtEpochMs
        )
        if (affectedRows > 0) {
            return SyncMutationResult.Applied(updatedAtEpochMs = updatedAtEpochMs)
        }
        val existing: AccountEntity = dao.findAccountById(accountId)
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
                isApproved = row.isApproved,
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

    override suspend fun markStatementPaid(statementId: String): Unit {
        val existing: CardStatementEntity = dao.findStatementById(statementId)
            ?: return
        if (existing.deletedAtEpochMs != null) {
            return
        }
        dao.updateStatementPayment(
            id = statementId,
            paidMinor = existing.totalDueMinor,
            status = "PAID",
            updatedAt = clock.millis()
        )
    }

    override suspend fun reopenStatement(statementId: String): Unit {
        val existing: CardStatementEntity = dao.findStatementById(statementId)
            ?: return
        if (existing.deletedAtEpochMs != null) {
            return
        }
        val nowEpochMs: Long = clock.millis()
        val status: String = if (existing.dueDateEpochMs < nowEpochMs) {
            "OVERDUE"
        } else {
            "OPEN"
        }
        dao.updateStatementPayment(
            id = statementId,
            paidMinor = 0L,
            status = status,
            updatedAt = nowEpochMs
        )
    }

    override suspend fun updateStatementPaymentIfNewer(
        update: StatementPaymentUpdate
    ): SyncMutationResult {
        require(update.status in ALLOWED_STATEMENT_STATUSES) {
            "status must be OPEN, PARTIAL, OVERDUE, or PAID"
        }
        require(update.paidMinor >= 0L) { "paidMinor must be >= 0" }
        val affectedRows: Int = dao.updateStatementPaymentIfNewer(
            id = update.statementId,
            paidMinor = update.paidMinor,
            status = update.status,
            incomingUpdatedAtEpochMs = update.updatedAtEpochMs
        )
        if (affectedRows > 0) {
            return SyncMutationResult.Applied(updatedAtEpochMs = update.updatedAtEpochMs)
        }
        val existing: CardStatementEntity = dao.findStatementById(update.statementId)
            ?: return SyncMutationResult.NotFound
        if (existing.deletedAtEpochMs != null) {
            return SyncMutationResult.NotReviewable
        }
        return SyncMutationResult.Conflict(currentUpdatedAtEpochMs = existing.updatedAtEpochMs)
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
                val resolved: AccountResolveResult = AccountMatcher.resolveOrCreate(
                    existing = existing,
                    bankCode = key.sourceBankCode,
                    instrumentType = instrumentType,
                    lastDigits = key.instrumentLastDigits,
                    nowEpochMs = nowEpochMs
                )
                if (resolved.isNew) {
                    dao.insertAccount(resolved.account)
                    existing.add(resolved.account)
                } else if (resolved.shouldPersist) {
                    dao.updateAccountKind(
                        id = resolved.account.id,
                        kind = resolved.account.kind,
                        displayName = resolved.account.displayName,
                        updatedAt = nowEpochMs
                    )
                    val index: Int = existing.indexOfFirst { account -> account.id == resolved.account.id }
                    if (index >= 0) {
                        existing[index] = resolved.account
                    }
                }
                dao.backfillAccountId(
                    accountId = resolved.account.id,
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

    private companion object {
        private val ALLOWED_KINDS: Set<String> = setOf("CREDIT_CARD", "DEBIT_CARD", "BANK")
        private val ALLOWED_STATEMENT_STATUSES: Set<String> =
            setOf("OPEN", "PARTIAL", "OVERDUE", "PAID")
        private val LAST_DIGITS_PATTERN: Regex = Regex("^[0-9]{3,6}$")
    }
}
