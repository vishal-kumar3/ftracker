package com.ftracker.mobile.feature.accounts.data

import com.ftracker.mobile.feature.accounts.data.local.UtilizationTarget
import androidx.room.withTransaction
import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.core.transactions.PaymentInstrumentType
import com.ftracker.mobile.feature.accounts.data.local.AccountDao
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.AccountIdentifierEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity
import com.ftracker.mobile.feature.accounts.data.local.StatementHandPaymentEntity
import com.ftracker.mobile.feature.accounts.data.local.StatementSummaryEntity
import com.ftracker.mobile.feature.accounts.domain.RewardsSummary
import com.ftracker.mobile.feature.accounts.domain.AccountCreateRequest
import com.ftracker.mobile.feature.accounts.domain.AccountApproval
import com.ftracker.mobile.feature.accounts.domain.AccountMatcher
import com.ftracker.mobile.feature.accounts.domain.CardLook
import com.ftracker.mobile.feature.accounts.domain.CardMergeResult
import com.ftracker.mobile.feature.accounts.domain.AccountMetadataUpdate
import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import com.ftracker.mobile.feature.accounts.domain.AccountStatementDay
import com.ftracker.mobile.feature.accounts.domain.AccountResolveResult
import com.ftracker.mobile.feature.accounts.domain.AccountSyncItem
import com.ftracker.mobile.feature.accounts.domain.AccountSyncPage
import com.ftracker.mobile.feature.accounts.domain.HandPayment
import com.ftracker.mobile.feature.accounts.domain.StatementPaymentAllocation
import com.ftracker.mobile.feature.accounts.domain.StatementPaymentUpdate
import com.ftracker.mobile.feature.accounts.domain.StatementSyncItem
import com.ftracker.mobile.feature.accounts.domain.StatementSyncPage
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionInboxDao
import com.ftracker.mobile.feature.transactions.domain.SyncMutationResult
import com.ftracker.mobile.feature.transactions.domain.TransactionSyncCursor
import com.ftracker.mobile.feature.transactions.data.CounterpartyLearner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.util.UUID

class RoomAccountRepository(
    private val database: FtrackerDatabase,
    private val dao: AccountDao = database.accountDao(),
    private val transactionInboxDao: TransactionInboxDao = database.transactionInboxDao(),
    private val clock: Clock = Clock.systemUTC()
) : AccountRepository {
    override suspend fun listIdentifiers(accountId: String): List<AccountIdentifierEntity> =
        dao.listIdentifiers(accountId)
    override suspend fun addIssuerAlias(accountId: String, bankCode: String, digits: String): Boolean {
        val account: AccountEntity = dao.findAccountById(accountId) ?: return false
        if (account.deletedAtEpochMs != null) return false
        val now: Long = clock.millis()
        val value: String = "${bankCode.trim().uppercase()}:${digits.trim()}"
        val existing: AccountIdentifierEntity? = dao.findIdentifierAnyState(
            accountId, AccountIdentifierEntity.ISSUER_ALIAS, value
        )
        if (existing != null) {
            return dao.restoreAndRepointIdentifier(
                existing.id, accountId, AccountIdentifierEntity.SOURCE_USER, now
            ) > 0
        }
        val identifier: AccountIdentifierEntity = AccountIdentifierEntity.issuerAlias(
            accountId, bankCode.trim().uppercase(), digits.trim(), AccountIdentifierEntity.SOURCE_USER, now
        )
        return dao.insertIdentifier(identifier) != -1L
    }
    override suspend fun softDeleteIdentifier(id: String): Boolean =
        dao.softDeleteIdentifier(id, clock.millis()) > 0
    override suspend fun restoreIdentifier(id: String): Boolean =
        dao.restoreIdentifier(id, clock.millis()) > 0
    private val counterpartyLearner: CounterpartyLearner by lazy {
        CounterpartyLearner(database.counterpartyDao(), transactionInboxDao, database)
    }
    private val statementPaymentLinker: StatementPaymentLinker by lazy {
        StatementPaymentLinker(database = database, accountDao = dao, transactionDao = transactionInboxDao, clock = clock)
    }

    override fun observeRewardEntries(): Flow<List<RewardEntryEntity>> = dao.observeRewardEntries()

    override fun observeStatementSummaries(): Flow<List<StatementSummaryEntity>> = dao.observeStatementSummaries()

    override suspend fun listStatementSummaries(): List<StatementSummaryEntity> = dao.listStatementSummaries()

    override suspend fun listRewardEntriesForSync(afterUpdatedAtEpochMs: Long): List<RewardEntryEntity> =
        dao.listRewardEntriesForSync(afterUpdatedAtEpochMs)

    override suspend fun setPointValue(accountId: String, pointValueMilliRupees: Int?): Boolean {
        require(pointValueMilliRupees == null || pointValueMilliRupees in 1..MAX_POINT_VALUE_MILLI_RUPEES) {
            "pointValueMilliRupees must be 1-$MAX_POINT_VALUE_MILLI_RUPEES or null"
        }
        return dao.setPointValue(accountId, pointValueMilliRupees, clock.millis()) > 0
    }

    override suspend fun setOwnAccount(accountId: String, isOwn: Boolean): Boolean =
        dao.setOwnAccount(accountId, isOwn, clock.millis()) > 0

    override suspend fun setUtilizationTarget(accountId: String, percent: Int): Boolean {
        require(UtilizationTarget.isValid(percent)) { "utilizationTargetPercent must be 0-100" }
        return dao.setUtilizationTarget(accountId, percent, clock.millis()) > 0
    }

    override suspend fun addRewardEntry(
        accountId: String,
        kind: String,
        points: Long,
        occurredAtEpochMs: Long,
        note: String?
    ): RewardEntryEntity? {
        require(kind in RewardsSummary.KINDS) { "kind must be one of ${RewardsSummary.KINDS}" }
        // A statement balance may be 0; a movement must be at least 1 point.
        val minPoints: Long = if (kind == RewardsSummary.BALANCE) 0L else 1L
        require(points in minPoints..MAX_REWARD_POINTS) { "points must be $minPoints-$MAX_REWARD_POINTS" }
        val account: AccountEntity = dao.findAccountById(accountId) ?: return null
        if (account.deletedAtEpochMs != null || account.kind != "CREDIT_CARD") {
            return null
        }
        val now: Long = clock.millis()
        val entry: RewardEntryEntity = RewardEntryEntity(
            id = UUID.randomUUID().toString(),
            accountId = accountId,
            kind = kind,
            points = points,
            occurredAtEpochMs = occurredAtEpochMs,
            note = note?.trim()?.take(MAX_NOTE_CHARS)?.ifEmpty { null },
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
            deletedAtEpochMs = null
        )
        dao.insertRewardEntry(entry)
        return entry
    }

    override suspend fun deleteRewardEntry(id: String): Boolean = dao.softDeleteRewardEntry(id, clock.millis()) > 0

    override suspend fun restoreRewardEntry(id: String): Boolean = dao.restoreRewardEntry(id, clock.millis()) > 0

    override fun observeAccounts(): Flow<List<AccountEntity>> {
        return dao.observeAccounts()
    }

    override fun observeLinkedStatementSums(): Flow<Map<String, Long>> =
        dao.observeLinkedStatementSums().map { rows -> rows.associate { row -> row.statementId to row.linkedMinor } }

    override fun observeHandPayments(): Flow<List<HandPayment>> =
        dao.observeHandPayments().map { rows -> rows.map { row -> row.toDomain() } }

    override fun observeStatements(): Flow<List<CardStatementEntity>> {
        return dao.observeStatements()
    }

    override fun observeActiveTransactions(): Flow<List<TransactionEntity>> {
        return transactionInboxDao.observeActiveTransactions()
    }

    override suspend fun listActiveAccounts(): List<AccountEntity> {
        return dao.listActiveAccounts()
    }

    override suspend fun createAccount(request: AccountCreateRequest): SyncMutationResult {
        require(request.displayName.isNotBlank()) { "displayName must not be blank" }
        require(request.bankCode.isNotBlank()) { "bankCode must not be blank" }
        require(request.lastDigits.matches(LAST_DIGITS_PATTERN)) { "lastDigits must be 3-6 digits" }
        require(request.kind in ALLOWED_KINDS) { "kind must be CREDIT_CARD, DEBIT_CARD, BANK, or WALLET" }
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
                colorHex = request.colorHex ?: CardLook.leastUsed(
                    dao.listCaptureIdentities().map { row -> CardLook.of(row.colorHex, row.id) }
                ).hex,
                isArchived = false,
                isApproved = request.isApproved,
                createdAtEpochMs = nowEpochMs,
                updatedAtEpochMs = nowEpochMs,
                deletedAtEpochMs = null,
                statementDay = AccountStatementDay.applyEdit(request.statementDay, null, request.kind)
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
        kind: String?,
        bankCode: String?,
        lastDigits: String?,
        creditLimitMinor: Long?,
        rewardBaseBps: Int?,
        isArchived: Boolean,
        isApproved: Boolean,
        statementDay: Int?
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
        statementDay = statementDay,
        colorHex = null
    )

    override suspend fun updateAccount(
        accountId: String,
        displayName: String,
        kind: String?,
        bankCode: String?,
        lastDigits: String?,
        creditLimitMinor: Long?,
        rewardBaseBps: Int?,
        isArchived: Boolean,
        isApproved: Boolean,
        statementDay: Int?,
        colorHex: String?
    ): Boolean {
        require(displayName.isNotBlank()) { "displayName must not be blank" }
        val existing: AccountEntity = dao.findAccountById(accountId) ?: return false
        if (existing.deletedAtEpochMs != null) {
            return false
        }
        val nextKind: String = kind ?: existing.kind
        val nextBank: String? = bankCode?.trim()?.uppercase() ?: existing.bankCode
        val nextDigits: String? = lastDigits?.trim() ?: existing.lastDigits
        require(nextKind in ALLOWED_KINDS) { "kind must be CREDIT_CARD, DEBIT_CARD, BANK, or WALLET" }
        if (isApproved && !AccountApproval.canApprove(nextKind, creditLimitMinor)) {
            return false
        }
        if (bankCode != null) {
            require(bankCode.isNotBlank()) { "bankCode must not be blank" }
        }
        if (nextDigits != null) {
            require(nextDigits.matches(LAST_DIGITS_PATTERN)) { "lastDigits must be 3-6 digits" }
        }
        val matchKeyChanged: Boolean =
            existing.kind != nextKind ||
                existing.bankCode != nextBank ||
                existing.lastDigits != nextDigits
        if (matchKeyChanged) {
            val conflict: AccountEntity? = dao.findByMatchKey(
                kind = nextKind,
                bankCode = nextBank,
                lastDigits = nextDigits
            )
            if (conflict != null && conflict.id != accountId) {
                return false
            }
        }
        dao.updateAccountMetadata(
            id = accountId,
            displayName = displayName.trim(),
            kind = nextKind,
            bankCode = nextBank,
            lastDigits = nextDigits,
            creditLimitMinor = creditLimitMinor,
            rewardBaseBps = rewardBaseBps,
            rewardCategoryJson = existing.rewardCategoryJson,
            colorHex = colorHex ?: existing.colorHex,
            statementDay = AccountStatementDay.applyEdit(statementDay, existing.statementDay, nextKind),
            isArchived = isArchived,
            isApproved = isApproved,
            updatedAt = clock.millis()
        )
        if (isApproved) {
            counterpartyLearner.ensureOwnAccount(existing.copy(
                displayName = displayName.trim(),
                kind = nextKind,
                bankCode = nextBank,
                lastDigits = nextDigits
            ), clock.millis())
        }
        return true
    }

    override suspend fun updateAccountIfNewer(update: AccountMetadataUpdate): SyncMutationResult {
        val existing: AccountEntity = dao.findAccountById(update.accountId)
            ?: return SyncMutationResult.NotFound
        if (existing.deletedAtEpochMs != null) {
            return SyncMutationResult.NotReviewable
        }
        val kind: String = update.kind ?: existing.kind
        val bankCode: String? = update.bankCode ?: existing.bankCode
        val lastDigits: String? = update.lastDigits ?: existing.lastDigits
        val matchKeyChanged: Boolean =
            existing.kind != kind ||
                existing.bankCode != bankCode ||
                existing.lastDigits != lastDigits
        if (matchKeyChanged && bankCode != null && lastDigits != null) {
            val conflict: AccountEntity? = dao.findByMatchKey(
                kind = kind,
                bankCode = bankCode,
                lastDigits = lastDigits
            )
            if (conflict != null && conflict.id != update.accountId) {
                return SyncMutationResult.Conflict(currentUpdatedAtEpochMs = existing.updatedAtEpochMs)
            }
        }
        val affectedRows: Int = dao.updateAccountIfNewer(
            id = update.accountId,
            displayName = update.displayName,
            kind = kind,
            bankCode = bankCode,
            lastDigits = lastDigits,
            creditLimitMinor = update.creditLimitMinor,
            rewardBaseBps = update.rewardBaseBps,
            rewardCategoryJson = update.rewardCategoryJson,
            colorHex = update.colorHex,
            statementDay = AccountStatementDay.applyEdit(update.statementDay, existing.statementDay, kind),
            isArchived = update.isArchived,
            isApproved = update.isApproved,
            incomingUpdatedAtEpochMs = update.updatedAtEpochMs
        )
        if (affectedRows > 0) {
            // Same side effect as the phone edit, so own-transfer matching sees an approval at once.
            if (update.isApproved) {
                counterpartyLearner.ensureOwnAccount(
                    existing.copy(displayName = update.displayName, kind = kind, bankCode = bankCode, lastDigits = lastDigits),
                    clock.millis()
                )
            }
            return SyncMutationResult.Applied(updatedAtEpochMs = update.updatedAtEpochMs)
        }
        return SyncMutationResult.Conflict(currentUpdatedAtEpochMs = existing.updatedAtEpochMs)
    }

    override suspend fun mergeCard(source: String, target: String): CardMergeResult = database.withTransaction {
        val from: AccountEntity = dao.findAccountById(source) ?: return@withTransaction CardMergeResult.Ineligible
        val to: AccountEntity = dao.findAccountById(target) ?: return@withTransaction CardMergeResult.Ineligible
        if (!AccountMatcher.canMergeCard(from, to)) return@withTransaction CardMergeResult.Ineligible
        dao.overlappingPeriod(source, target)?.let { return@withTransaction CardMergeResult.Overlap(it) }
        val now: Long = clock.millis()
        dao.moveTransactions(source, target, now)
        dao.moveStatements(source, target, now)
        dao.moveRewards(source, target, now)
        dao.moveSummaries(source, target, now)
        dao.markMerged(source, target, now)
        if (from.bankCode != null && from.lastDigits != null) {
            dao.insertIdentifier(AccountIdentifierEntity.issuerAlias(target, from.bankCode, from.lastDigits, AccountIdentifierEntity.SOURCE_MERGE, now))
        }
        statementPaymentLinker.reallocateCard(target)
        CardMergeResult.Merged
    }

    override suspend fun rejectAccount(accountId: String): Unit {
        val deletedAt: Long = clock.millis()
        database.withTransaction {
            dao.softDeleteAccount(id = accountId, deletedAt = deletedAt)
            transactionInboxDao.rejectByAccountId(accountId = accountId, deletedAt = deletedAt)
            transactionInboxDao.dismissAlertsForAccount(accountId = accountId, dismissedAt = deletedAt)
        }
    }

    override suspend fun rejectAccountIfNewer(
        accountId: String,
        updatedAtEpochMs: Long
    ): SyncMutationResult {
        return database.withTransaction {
            val affectedRows: Int = dao.softDeleteAccountIfNewer(
                id = accountId,
                incomingUpdatedAtEpochMs = updatedAtEpochMs
            )
            if (affectedRows > 0) {
                transactionInboxDao.rejectByAccountId(
                    accountId = accountId,
                    deletedAt = updatedAtEpochMs
                )
                transactionInboxDao.dismissAlertsForAccount(
                    accountId = accountId,
                    dismissedAt = updatedAtEpochMs
                )
                return@withTransaction SyncMutationResult.Applied(updatedAtEpochMs = updatedAtEpochMs)
            }
            val existing: AccountEntity = dao.findAccountById(accountId)
                ?: return@withTransaction SyncMutationResult.NotFound
            if (existing.deletedAtEpochMs != null) {
                return@withTransaction SyncMutationResult.NotReviewable
            }
            SyncMutationResult.Conflict(currentUpdatedAtEpochMs = existing.updatedAtEpochMs)
        }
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
                deletedAtEpochMs = row.deletedAtEpochMs,
                statementDay = row.statementDay,
                pointValueMilliRupees = row.pointValueMilliRupees,
                utilizationTargetPercent = row.utilizationTargetPercent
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

    override suspend fun markStatementPaid(statementId: String): StatementPaymentUpdate? {
        val existing: CardStatementEntity = dao.findStatementById(statementId)
            ?: return null
        if (existing.deletedAtEpochMs != null) {
            return null
        }
        dao.updateStatementPayment(
            id = statementId,
            paidMinor = existing.totalDueMinor,
            status = "PAID",
            updatedAt = clock.millis()
        )
        return StatementPaymentUpdate(
            statementId = statementId,
            paidMinor = existing.paidMinor,
            status = existing.status,
            updatedAtEpochMs = existing.updatedAtEpochMs
        )
    }

    override suspend fun recordStatementPayment(
        statementId: String,
        amountMinor: Long
    ): StatementPaymentUpdate? = database.withTransaction {
        if (amountMinor <= 0L) {
            return@withTransaction null
        }
        val existing: CardStatementEntity = dao.findStatementById(statementId)
            ?: return@withTransaction null
        if (existing.deletedAtEpochMs != null || existing.paidMinor >= existing.totalDueMinor) {
            return@withTransaction null
        }
        val previous: StatementPaymentUpdate = StatementPaymentUpdate(
            statementId = statementId,
            paidMinor = existing.paidMinor,
            status = existing.status,
            updatedAtEpochMs = existing.updatedAtEpochMs
        )
        val sum: Long = if (existing.paidMinor > Long.MAX_VALUE - amountMinor) {
            Long.MAX_VALUE
        } else {
            existing.paidMinor + amountMinor
        }
        val paidMinor: Long = minOf(existing.totalDueMinor, sum)
        val nowEpochMs: Long = clock.millis()
        val updatedAtEpochMs: Long = maxOf(nowEpochMs, existing.updatedAtEpochMs + 1L)
        val status: String = StatementPaymentAllocation.statusFor(
            paidMinor = paidMinor,
            totalDueMinor = existing.totalDueMinor,
            dueDateEpochMs = existing.dueDateEpochMs,
            nowEpochMs = nowEpochMs
        )
        val derivedMinor: Long = derivedPaidMinor(existing)
        if (dao.updateStatementPayment(statementId, paidMinor, status, updatedAtEpochMs) == 0) {
            return@withTransaction null
        }
        // A statement the user holds below what was detected (reopened) stays a plain override.
        if (existing.paidMinor < derivedMinor) {
            return@withTransaction previous
        }
        val handPayment: StatementHandPaymentEntity = StatementHandPaymentEntity(
            id = UUID.randomUUID().toString(),
            statementId = statementId,
            amountMinor = paidMinor - existing.paidMinor,
            recordedAtEpochMs = nowEpochMs,
            excludedTransactionIds = dao.listStatementPaymentsForAccount(existing.accountId)
                .joinToString(",") { link -> link.transactionId },
            matchedMinor = 0L
        )
        dao.upsertHandPayment(handPayment)
        // An amount set earlier (web edit, pre-v19) is kept apart so each can match its own repayment.
        if (existing.paidMinor > derivedMinor) {
            dao.upsertHandPayment(
                handPayment.copy(
                    id = handPayment.id + PRIOR_HAND_PAYMENT_SUFFIX,
                    amountMinor = existing.paidMinor - derivedMinor,
                    recordedAtEpochMs = existing.updatedAtEpochMs
                )
            )
        }
        statementPaymentLinker.reallocateCard(existing.accountId)
        previous.copy(handPaymentId = handPayment.id)
    }

    override suspend fun restoreStatementPayment(previous: StatementPaymentUpdate): Unit = database.withTransaction {
        val existing: CardStatementEntity = dao.findStatementById(previous.statementId)
            ?: return@withTransaction
        if (existing.deletedAtEpochMs != null) {
            return@withTransaction
        }
        var paidMinor: Long = previous.paidMinor
        var status: String = previous.status
        val updatedAtEpochMs: Long = maxOf(clock.millis(), existing.updatedAtEpochMs + 1L)
        previous.handPaymentId?.let { handPaymentId ->
            dao.deleteHandPayment(handPaymentId)
            dao.deleteHandPayment(handPaymentId + PRIOR_HAND_PAYMENT_SUFFIX)
            // Repayments detected since the record was made still count after undoing it.
            paidMinor = maxOf(previous.paidMinor, derivedPaidMinor(existing))
            status = StatementPaymentAllocation.statusFor(
                paidMinor = paidMinor,
                totalDueMinor = existing.totalDueMinor,
                dueDateEpochMs = existing.dueDateEpochMs,
                nowEpochMs = updatedAtEpochMs
            )
        }
        dao.updateStatementPayment(
            id = previous.statementId,
            paidMinor = paidMinor,
            status = status,
            updatedAt = updatedAtEpochMs
        )
        statementPaymentLinker.reallocateCard(existing.accountId)
    }

    private suspend fun derivedPaidMinor(statement: CardStatementEntity): Long {
        return StatementPaymentAllocation.paidMinor(
            totalDueMinor = statement.totalDueMinor,
            linkedMinor = statementPaymentLinker.linkedSum(statement.id),
            hands = dao.listHandPayments(statement.id).map { row -> row.toDomain() }
        )
    }

    override suspend fun reopenStatement(statementId: String): Unit {
        val existing: CardStatementEntity = dao.findStatementById(statementId)
            ?: return
        if (existing.deletedAtEpochMs != null) {
            return
        }
        // Undo of a hand mark-paid falls back to what linked repayments cover; on a statement those
        // repayments paid, reopening is a user override to unpaid that later relinks leave alone.
        dao.deleteHandPayments(statementId)
        val linkedMinor: Long = statementPaymentLinker.linkedSum(statementId)
        val paidMinor: Long = if (existing.paidMinor != linkedMinor) linkedMinor else 0L
        val nowEpochMs: Long = clock.millis()
        dao.updateStatementPayment(
            id = statementId,
            paidMinor = paidMinor,
            status = StatementPaymentAllocation.statusFor(
                paidMinor = paidMinor,
                totalDueMinor = existing.totalDueMinor,
                dueDateEpochMs = existing.dueDateEpochMs,
                nowEpochMs = nowEpochMs
            ),
            updatedAt = nowEpochMs
        )
        statementPaymentLinker.reallocateCard(existing.accountId)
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
            // An edit below what was recorded by hand withdraws those records.
            if (update.paidMinor < dao.listHandPayments(update.statementId).sumOf { row -> row.amountMinor }) {
                dao.deleteHandPayments(update.statementId)
            }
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
            val existing: MutableList<AccountEntity> = dao.listCaptureIdentities().toMutableList()
            val nowEpochMs: Long = clock.millis()
            for (key in keys) {
                val digits: String = key.instrumentLastDigits
                val instrumentType: PaymentInstrumentType = runCatching {
                    PaymentInstrumentType.valueOf(key.instrumentType)
                }.getOrDefault(PaymentInstrumentType.UNKNOWN)
                if (instrumentType == PaymentInstrumentType.CARD) continue
                if (AccountMatcher.ambiguousSuffix(existing, key.sourceBankCode, instrumentType, digits)) continue
                val resolved: AccountResolveResult = AccountMatcher.resolveOrCreate(
                    existing = existing,
                    bankCode = key.sourceBankCode,
                    instrumentType = instrumentType,
                    lastDigits = digits,
                    nowEpochMs = nowEpochMs
                )
                if (resolved.isNew) {
                    if (dao.insertAccount(resolved.account) == -1L) continue
                    existing.add(resolved.account)
                } else if (resolved.shouldPersist) {
                    val changed: Int = dao.updateAccountKind(
                        id = resolved.account.id,
                        kind = resolved.account.kind,
                        displayName = resolved.account.displayName,
                        lastDigits = resolved.account.lastDigits,
                        updatedAt = nowEpochMs
                    )
                    if (changed == 0) continue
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
        private const val PRIOR_HAND_PAYMENT_SUFFIX: String = ":prior"
        private val ALLOWED_KINDS: Set<String> = setOf("CREDIT_CARD", "DEBIT_CARD", "BANK", "WALLET")
        private val ALLOWED_STATEMENT_STATUSES: Set<String> =
            setOf("OPEN", "PARTIAL", "OVERDUE", "PAID")
        const val MAX_POINT_VALUE_MILLI_RUPEES: Int = 100_000
        const val MAX_REWARD_POINTS: Long = 100_000_000L
        const val MAX_NOTE_CHARS: Int = 120
        private val LAST_DIGITS_PATTERN: Regex = Regex("^[0-9]{3,6}$")
    }
}
