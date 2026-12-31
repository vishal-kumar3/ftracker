package com.ftracker.mobile.feature.transactions.data

import androidx.room.withTransaction
import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.core.transactions.CaptureKind
import com.ftracker.mobile.core.transactions.CounterpartyIdentifiers
import com.ftracker.mobile.core.transactions.IdentifierKey
import com.ftracker.mobile.core.transactions.OwnTransferProposal
import com.ftracker.mobile.core.transactions.TransferLeg
import com.ftracker.mobile.feature.insights.domain.MoneyKindTags
import com.ftracker.mobile.feature.budgets.domain.BudgetableCategories
import com.ftracker.mobile.core.transactions.MoneyInSignals
import com.ftracker.mobile.core.transactions.PaymentInstrumentType
import com.ftracker.mobile.core.transactions.RegexTransactionParser
import com.ftracker.mobile.core.transactions.SenderRegistry
import com.ftracker.mobile.core.transactions.TeachSpan
import com.ftracker.mobile.core.transactions.TransactionAlertInput
import com.ftracker.mobile.core.transactions.UserAlertTemplate
import com.ftracker.mobile.core.transactions.UserTemplateMatcher
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionParseResult
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.accounts.data.StatementPaymentLinker
import com.ftracker.mobile.core.transactions.ParsedTransaction
import com.ftracker.mobile.feature.accounts.data.local.AccountDao
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.AccountIdentifierEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity
import com.ftracker.mobile.feature.accounts.domain.CardLook
import com.ftracker.mobile.feature.accounts.domain.StatementRewards
import com.ftracker.mobile.feature.accounts.domain.StatementSummaries
import com.ftracker.mobile.feature.accounts.domain.StatementSummaryUpsert
import com.ftracker.mobile.feature.rules.domain.MerchantRuleMatcher
import com.ftracker.mobile.feature.rules.domain.MerchantRuleRow
import com.ftracker.mobile.feature.rules.domain.MerchantRuleStore
import com.ftracker.mobile.feature.accounts.domain.AccountMatcher
import com.ftracker.mobile.feature.accounts.domain.AccountResolveResult
import com.ftracker.mobile.feature.accounts.domain.AccountApproval
import com.ftracker.mobile.feature.transactions.data.export.CsvLedgerExporter
import com.ftracker.mobile.feature.transactions.data.export.CsvLedgerFile
import com.ftracker.mobile.feature.transactions.data.export.CsvLedgerParser
import com.ftracker.mobile.feature.transactions.data.export.CsvTransactionRow
import com.ftracker.mobile.feature.transactions.data.export.CsvUnmatchedAlertRow
import com.ftracker.mobile.feature.transactions.data.local.CapturedAlertEntity
import com.ftracker.mobile.feature.transactions.data.local.CapturedAlertWithTransaction
import com.ftracker.mobile.feature.transactions.data.local.ReconcileCandidateRow
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionInboxDao
import com.ftracker.mobile.feature.transactions.data.local.TransactionFactDao
import com.ftracker.mobile.feature.transactions.data.local.UserAlertTemplateDao
import com.ftracker.mobile.feature.transactions.data.local.UserAlertTemplateEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionFactEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionSyncRow
import com.ftracker.mobile.feature.transactions.data.local.UnmatchedAlertExportRow
import com.ftracker.mobile.feature.transactions.data.local.InboxTwinState
import com.ftracker.mobile.feature.transactions.domain.AlertFingerprint
import com.ftracker.mobile.feature.transactions.domain.AnnotationsSyncUpdate
import com.ftracker.mobile.feature.transactions.domain.CategorySyncUpdate
import com.ftracker.mobile.feature.transactions.domain.DeleteSyncUpdate
import com.ftracker.mobile.feature.transactions.domain.CsvExportOptions
import com.ftracker.mobile.feature.transactions.domain.CsvImportResult
import com.ftracker.mobile.feature.transactions.domain.CaptureCounts
import com.ftracker.mobile.feature.transactions.domain.ManualTransactionCreate
import com.ftracker.mobile.feature.transactions.domain.ManualTransactionTitle
import com.ftracker.mobile.feature.transactions.domain.StatementImportMiss
import com.ftracker.mobile.feature.transactions.domain.StatementImportRequest
import com.ftracker.mobile.feature.transactions.domain.StatementImportResult
import com.ftracker.mobile.feature.transactions.domain.StatementImportTxn
import com.ftracker.mobile.feature.transactions.domain.StatementLineMatcher
import com.ftracker.mobile.feature.transactions.domain.SyncMutationResult
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.domain.TransactionOccurrenceDate
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import com.ftracker.mobile.feature.transactions.domain.UnmatchedTeachAlert
import com.ftracker.mobile.feature.transactions.domain.BankMessage
import com.ftracker.mobile.feature.transactions.domain.FamiliarSpendAutoApprove
import com.ftracker.mobile.feature.transactions.domain.PossibleDuplicateMatcher
import com.ftracker.mobile.feature.transactions.domain.TransactionSyncCursor
import com.ftracker.mobile.feature.transactions.domain.TransactionSyncItem
import com.ftracker.mobile.feature.transactions.domain.TransactionSyncPage
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyDao
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import com.ftracker.mobile.feature.transactions.domain.CounterpartyIdentifierSyncItem
import com.ftracker.mobile.feature.transactions.domain.CounterpartySyncItem
import com.ftracker.mobile.feature.transactions.domain.CounterpartySyncPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.io.Reader
import java.io.Writer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Clock
import java.util.UUID

class RoomTransactionInboxRepository(
    private val database: FtrackerDatabase,
    private val dao: TransactionInboxDao = database.transactionInboxDao(),
    private val accountDao: AccountDao = database.accountDao(),
    private val counterpartyDao: CounterpartyDao = database.counterpartyDao(),
    private val factDao: TransactionFactDao = database.transactionFactDao(),
    private val templateDao: UserAlertTemplateDao = database.userAlertTemplateDao(),
    private val clock: Clock = Clock.systemUTC(),
    private val csvLedgerExporter: CsvLedgerExporter = CsvLedgerExporter(),
    private val csvLedgerParser: CsvLedgerParser = CsvLedgerParser(),
    private val onStatementCaptured: ((CardStatementEntity) -> Unit)? = null,
    private val ruleStore: MerchantRuleStore? = null,
    private val isFamiliarAutoFileEnabled: () -> Boolean = { true },
    private val onUserApproved: (String) -> Unit = {},
    private val onUserRemoved: (List<String>) -> Unit = {},
    private val userRemovedIds: () -> Set<String> = { emptySet() }
) : TransactionInboxRepository {
    // Capture also dismisses alerts (statements, repeats, transfer legs), so only ids the user removed count.
    override fun observeRemovedCount(sinceEpochMs: Long): Flow<Int> =
        dao.removedSince(sinceEpochMs).map { alertIds: List<String> ->
            val removed: Set<String> = userRemovedIds()
            alertIds.count { alertId: String -> alertId in removed }
        }

    override fun observeCaptureCounts(dayStartEpochMs: Long): Flow<CaptureCounts> =
        combine(
            dao.readSince(dayStartEpochMs),
            dao.notUnderstoodSince(dayStartEpochMs),
            dao.lastAlertSince(dayStartEpochMs)
        ) { readCount: Int, notUnderstoodCount: Int, lastAlertAtEpochMs: Long? ->
            CaptureCounts(readCount, notUnderstoodCount, lastAlertAtEpochMs)
        }

    override suspend fun assignAccount(transactionId: String, accountId: String, rememberAlias: Boolean): Boolean {
        return database.withTransaction {
            val row: TransactionEntity = dao.findTransactionById(transactionId) ?: return@withTransaction false
            if (row.deletedAtEpochMs != null || row.isReviewed || row.type == "TRANSFER") {
                return@withTransaction false
            }
            val account: AccountEntity = accountDao.findAccountById(accountId)
                ?.takeIf { it.deletedAtEpochMs == null } ?: return@withTransaction false
            val now: Long = clock.millis()
            val instrumentType: String = if (account.kind == "CREDIT_CARD") "CREDIT_CARD"
                else if (account.kind == "DEBIT_CARD") "DEBIT_CARD"
                else "ACCOUNT"
            val updated: Int = dao.assignAccount(transactionId, accountId, instrumentType, now)
            if (updated > 0 && rememberAlias && !row.instrumentLastDigits.isNullOrBlank()) {
                val bankCode: String? = row.sourceBankCode ?: account.bankCode
                if (bankCode != null) {
                    val value: String = "$bankCode:${row.instrumentLastDigits}"
                    val existing: AccountIdentifierEntity? = accountDao.findIdentifierAnyState(
                        accountId, AccountIdentifierEntity.ISSUER_ALIAS, value
                    )
                    if (existing != null) {
                        accountDao.restoreAndRepointIdentifier(
                            existing.id, accountId, AccountIdentifierEntity.SOURCE_USER, now
                        )
                    } else {
                        accountDao.insertIdentifier(
                            AccountIdentifierEntity.issuerAlias(
                                accountId = accountId,
                                bankCode = bankCode,
                                digits = row.instrumentLastDigits,
                                source = AccountIdentifierEntity.SOURCE_USER,
                                nowEpochMs = now
                            )
                        )
                    }
                }
            }
            updated > 0
        }
    }
    private val statementPaymentLinker: StatementPaymentLinker by lazy {
        StatementPaymentLinker(database = database, accountDao = accountDao, transactionDao = dao, clock = clock)
    }
    private val counterpartyLearner: CounterpartyLearner by lazy { CounterpartyLearner(counterpartyDao, dao, database) }
    // ponytail: in memory, so Undo only restores within this process, which outlives the toast.
    private val debitsFiledAsTransfer: MutableMap<String, TransactionEntity> = java.util.concurrent.ConcurrentHashMap()
    private val knownPayeeApprovals: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    private val creditsAbsorbed: MutableMap<String, String> = java.util.concurrent.ConcurrentHashMap()
    override suspend fun countSimilarToCounterparty(counterpartyId: String): Int = counterpartyLearner.similar(counterpartyId).size
    override suspend fun applyCounterpartyToSimilar(counterpartyId: String): Int =
        counterpartyLearner.applyToSimilar(counterpartyId, clock.millis())
    override suspend fun counterpartyIdForTransaction(transactionId: String): String? =
        dao.findTransactionById(transactionId)?.counterpartyId
    override suspend fun linkVpa(counterpartyId: String, vpa: String): Int =
        counterpartyLearner.linkVpa(counterpartyId, vpa, clock.millis(), applyToPast = true)
    override suspend fun linkVpa(counterpartyId: String, vpa: String, applyToPast: Boolean): Int =
        counterpartyLearner.linkVpa(counterpartyId, vpa, clock.millis(), applyToPast)
    override suspend fun restoreCounterpartyIdentifier(identifierId: String): Boolean =
        counterpartyLearner.restoreIdentifier(identifierId, clock.millis())
    override suspend fun splitCounterparty(
        counterpartyId: String,
        identifierIds: List<String>,
        newName: String
    ): String? = counterpartyLearner.split(counterpartyId, identifierIds, newName, clock.millis())
    override suspend fun undoSplitCounterparty(
        originalId: String,
        splitId: String,
        identifierIds: List<String>
    ): Boolean = counterpartyLearner.undoSplit(
        com.ftracker.mobile.feature.transactions.data.SplitUndo(originalId, splitId, identifierIds),
        clock.millis()
    )

    override fun observeInbox(): Flow<List<TransactionInboxItem>> = inboxItems(dao.observeInbox())

    override fun observePendingInbox(): Flow<List<TransactionInboxItem>> = inboxItems(dao.observePendingInbox())

    private fun inboxItems(source: Flow<List<CapturedAlertWithTransaction>>): Flow<List<TransactionInboxItem>> {
        return combine(
            source,
            accountDao.observeAccounts(),
            dao.observeInboxTwinStates()
        ) { rows, accounts, twinStates ->
            val accountsById: Map<String, AccountEntity> = accounts.associateBy { account -> account.id }
            val twinReviewedById: Map<String, Boolean> = twinStates.associate { state ->
                state.transactionId to state.twinReviewed
            }
            val twinsById: Map<String, InboxTwinState> = twinStates.associateBy { state -> state.transactionId }
            rows.map { row ->
                val item: TransactionInboxItem = mapInboxItem(row, accountsById, twinReviewedById)
                val twin: InboxTwinState? = item.transactionId?.let { id -> twinsById[id] }
                if (twin == null || !item.isPossibleDuplicate) item else item.copy(
                    duplicateOfMerchant = twin.twinMerchantName,
                    duplicateOfAmountMinor = twin.twinAmountMinor,
                    duplicateOfOccurredAtEpochMs = twin.twinOccurredAtEpochMs
                )
            }
        }.flowOn(Dispatchers.Default)
    }

    override suspend fun exportCardStatementsCsv(writer: Writer, privacy: com.ftracker.mobile.feature.transactions.domain.ExportPrivacy): Int {
        val accountsById: Map<String, AccountEntity> = accountDao.listActiveAccounts()
            .associateBy { account -> account.id }
        return csvLedgerExporter.writeCardStatements(
            writer = writer,
            statements = accountDao.listActiveStatementsForExport(),
            accountsById = accountsById,
            maskIdentifiers = privacy == com.ftracker.mobile.feature.transactions.domain.ExportPrivacy.MASKED
        )
    }

    override suspend fun exportLedgerCsv(options: CsvExportOptions, writer: Writer): Int {
        val unmatchedAlerts: List<UnmatchedAlertExportRow> = if (options.includeUnmatchedAlerts) {
            dao.listUnmatchedAlertsForExport(noiseParserVersion = NOISE_PARSER_VERSION)
        } else {
            emptyList()
        }
        val accountsById: Map<String, AccountEntity> = accountDao.listActiveAccounts()
            .associateBy { account -> account.id }
        return csvLedgerExporter.writeLedger(
            writer = writer,
            transactions = dao.listTransactionsForExport(includePending = options.includePending),
            unmatchedAlerts = unmatchedAlerts,
            accountsById = accountsById,
            maskRawText = if (options.showFullAlertText) false
                else options.privacy == com.ftracker.mobile.feature.transactions.domain.ExportPrivacy.MASKED
        )
    }

    override suspend fun importLedgerCsv(reader: Reader): CsvImportResult {
        val file: CsvLedgerFile = csvLedgerParser.parse(reader)
        return database.withTransaction {
            val accountIds: MutableMap<String, String> = mutableMapOf()
            file.transactions.forEach { row ->
                row.accountId?.takeIf { csvId -> csvId !in accountIds }?.let { csvId ->
                    resolveImportedAccount(csvId, row)?.let { resolved -> accountIds[csvId] = resolved }
                }
            }
            val rowByAccountId: Map<String?, CsvTransactionRow> = file.transactions.asReversed()
                .associateBy { row -> row.accountId }
            file.transactions.asSequence().mapNotNull { row -> row.transferCounterpartyAccountId }.distinct()
                .toList().forEach { counterpartyId ->
                    if (counterpartyId !in accountIds) {
                        val identity: CsvTransactionRow? = rowByAccountId[counterpartyId]
                        if (identity != null) {
                            resolveImportedAccount(counterpartyId, identity)?.let { resolved ->
                                accountIds[counterpartyId] = resolved
                            }
                        } else {
                            accountDao.findAccountById(counterpartyId)?.let { existing ->
                                accountIds[counterpartyId] = existing.id
                            }
                        }
                    }
                }
            var insertedUnmatched: Int = 0
            var skippedUnmatched: Int = 0
            file.unmatchedAlerts.forEach { row ->
                if (dao.findAlertById(row.id) != null) {
                    skippedUnmatched += 1
                } else if (insertUnmatchedAlert(row)) {
                    insertedUnmatched += 1
                } else {
                    skippedUnmatched += 1
                }
            }
            var insertedTransactions: Int = 0
            var skippedTransactions: Int = 0
            val insertedRows: MutableList<TransactionEntity> = mutableListOf()
            file.transactions.forEach { row ->
                if (dao.findTransactionById(row.id) != null) {
                    skippedTransactions += 1
                    return@forEach
                }
                val existingForAlert: TransactionEntity? = dao.findTransactionBySourceAlertId(row.sourceAlertId)
                if (existingForAlert != null) {
                    skippedTransactions += 1
                    return@forEach
                }
                if (!ensureTransactionAlert(row)) {
                    skippedTransactions += 1
                    return@forEach
                }
                val entity: TransactionEntity = row.toEntity(accountIds)
                val inserted: Long = dao.insertTransaction(entity)
                if (inserted == -1L) {
                    skippedTransactions += 1
                    return@forEach
                }
                insertedRows.add(entity)
                insertedTransactions += 1
            }
            insertedRows.forEach { entity ->
                val twinId: String? = entity.possibleDuplicateOfId
                if (twinId != null && dao.findTransactionById(twinId) == null) {
                    dao.clearImportedDuplicateFlag(entity.id)
                }
            }
            relinkCardPayments(*insertedRows.toTypedArray())
            CsvImportResult(
                insertedTransactions = insertedTransactions,
                skippedTransactions = skippedTransactions,
                insertedUnmatchedAlerts = insertedUnmatched,
                skippedUnmatchedAlerts = skippedUnmatched
            )
        }
    }

    override suspend fun capture(input: TransactionAlertInput, result: TransactionParseResult): Unit {
        if (!result.isCapturable) {
            return
        }
        val parsed: TransactionParseResult = withUserTemplates(input, result)
        val isNoise: Boolean = !parsed.isFinancialCandidate && parsed.noiseReason != null
        val nowEpochMs: Long = clock.millis()
        val fingerprint: String = AlertFingerprint.create(
            sourcePackage = input.sourcePackage,
            notificationKey = input.sourceId,
            title = input.title,
            text = input.text
        )
        database.withTransaction {
            val hasParsed: Boolean = parsed.transaction != null || parsed.statement != null
            val repost: CapturedAlertEntity? = dao.findAlertByFingerprint(fingerprint)
                ?: dao.findAlertRepost(
                    sourcePackage = input.sourcePackage,
                    title = input.title,
                    text = input.text,
                    fromEpochMs = input.postedAtEpochMs - AlertFingerprint.REPOST_WINDOW_MS,
                    toEpochMs = input.postedAtEpochMs + AlertFingerprint.REPOST_WINDOW_MS
                )
            if (repost != null) {
                refreshRepost(existing = repost, result = parsed, input = input, hasParsed = hasParsed, nowEpochMs = nowEpochMs)
                return@withTransaction
            }
            val insertResult: Long = dao.insertAlert(
                CapturedAlertEntity(
                    id = UUID.randomUUID().toString(),
                    fingerprint = fingerprint,
                    notificationKey = input.sourceId,
                    sourcePackage = input.sourcePackage,
                    title = input.title,
                    text = input.text,
                    normalizedText = parsed.normalizedText,
                    postedAtEpochMs = input.postedAtEpochMs,
                    firstSeenAtEpochMs = nowEpochMs,
                    lastSeenAtEpochMs = nowEpochMs,
                    parserVersion = if (isNoise) NOISE_PARSER_VERSION else PARSER_VERSION,
                    hasParsedTransaction = hasParsed,
                    dismissedAtEpochMs = if (isNoise) nowEpochMs else null,
                    channelKind = if (input.sourcePackage.contains("gmail", ignoreCase = true) ||
                        input.sourcePackage.contains("email", ignoreCase = true)) "EMAIL" else "NOTIFICATION",
                    senderId = input.title,
                    subText = input.text.takeIf { text -> text.length <= 160 },
                    isGroupSummary = input.isBundleLine,
                    parseReasons = parsed.transaction?.confidenceReasons
                        ?.joinToString(separator = ",") { reason -> reason.name },
                    matchedPatternId = parsed.matchedPatternId,
                    isNoise = isNoise,
                    noiseReason = parsed.noiseReason?.name,
                    alertKind = parsed.alertKind.name,
                    isTruncated = parsed.isTruncated
                )
            )
            val alert: CapturedAlertEntity = dao.findAlertByFingerprint(fingerprint)
                ?: return@withTransaction
            if (insertResult == CONFLICT_IGNORED) {
                refreshRepost(existing = alert, result = parsed, input = input, hasParsed = hasParsed, nowEpochMs = nowEpochMs)
                return@withTransaction
            }
            if (!isNoise) {
                persistParsedResult(
                    alert = alert,
                    result = parsed,
                    occurredAtEpochMs = parsed.transaction?.occurredAtEpochMs ?: input.postedAtEpochMs,
                    nowEpochMs = nowEpochMs
                )
            }
        }
    }

    // Exact duplicate (same key, or a Gmail-style re-post under a new key): keep one alert,
    // and attach the parse only if the stored copy never had one.
    private suspend fun refreshRepost(
        existing: CapturedAlertEntity,
        result: TransactionParseResult,
        input: TransactionAlertInput,
        hasParsed: Boolean,
        nowEpochMs: Long
    ): Unit {
        dao.updateLastSeen(fingerprint = existing.fingerprint, seenAt = nowEpochMs)
        if (!existing.hasParsedTransaction && !result.isFinancialCandidate && result.noiseReason != null) {
            dao.markAlertNoise(
                alertId = existing.id,
                parserVersion = NOISE_PARSER_VERSION,
                noiseReason = result.noiseReason.name,
                dismissedAt = nowEpochMs
            )
            return
        }
        if (!existing.hasParsedTransaction && hasParsed) {
            persistParsedResult(
                alert = existing,
                result = result,
                occurredAtEpochMs = result.transaction?.occurredAtEpochMs ?: input.postedAtEpochMs,
                nowEpochMs = nowEpochMs
            )
            dao.markAlertParsed(existing.id, result.matchedPatternId)
        }
    }

    // ponytail: O(n) regex over visible unmatched on each cold start. n is leftover
    // unknown-format inbox. If n grows, gate by parserVersion.
    override suspend fun bankMessage(alertId: String): BankMessage? {
        val alert: CapturedAlertEntity = dao.findAlertById(alertId) ?: return null
        // title == text is a CSV import that carried no alert text.
        if (alert.sourcePackage == MANUAL_SOURCE_PACKAGE || alert.title == alert.text) {
            return null
        }
        return BankMessage(alert.sourcePackage, alert.title, alert.text)
    }

    override suspend fun reparseUnmatchedAlerts(): Int {
        val parser: RegexTransactionParser = RegexTransactionParser()
        val alerts: List<CapturedAlertEntity> = dao.listVisibleUnmatchedAlerts()
        var changedCount: Int = 0
        for (alert: CapturedAlertEntity in alerts) {
            val input: TransactionAlertInput = TransactionAlertInput(
                sourceId = alert.notificationKey,
                sourcePackage = alert.sourcePackage,
                title = alert.title,
                text = alert.text,
                postedAtEpochMs = alert.postedAtEpochMs
            )
            val result: TransactionParseResult = withUserTemplates(input, parser.parseResult(input))
            val didChange: Boolean = database.withTransaction {
                if (result.transaction != null || result.statement != null) {
                    val persisted: Boolean = persistParsedResult(
                        alert = alert,
                        result = result,
                        occurredAtEpochMs = result.transaction?.occurredAtEpochMs ?: alert.postedAtEpochMs,
                        nowEpochMs = clock.millis()
                    )
                    if (persisted) {
                        dao.markAlertParsed(alert.id, result.matchedPatternId)
                    }
                    persisted
                } else if (result.noiseReason != null) {
                    dao.markAlertNoise(
                        alertId = alert.id,
                        parserVersion = NOISE_PARSER_VERSION,
                        noiseReason = result.noiseReason.name,
                        dismissedAt = clock.millis()
                    ) > 0
                } else if (!result.isFinancialCandidate) {
                    dao.dismissAlert(alertId = alert.id, dismissedAt = clock.millis()) > 0
                } else {
                    false
                }
            }
            if (didChange) {
                changedCount += 1
            }
        }
        return changedCount
    }

    override suspend fun unmatchedAlertForTeach(alertId: String): UnmatchedTeachAlert? {
        val alert: CapturedAlertEntity = dao.findAlertById(alertId) ?: return null
        if (alert.hasParsedTransaction || alert.dismissedAtEpochMs != null || alert.isNoise) {
            return null
        }
        return UnmatchedTeachAlert(
            alertId = alert.id,
            sender = alert.title,
            normalizedText = alert.normalizedText
        )
    }

    override suspend fun teachUnmatchedAlert(alertId: String, spans: List<TeachSpan>): Boolean {
        val alert: CapturedAlertEntity = dao.findAlertById(alertId) ?: return false
        if (alert.hasParsedTransaction || alert.dismissedAtEpochMs != null) {
            return false
        }
        val templateText: String = UserTemplateMatcher.buildTemplate(alert.normalizedText, spans) ?: return false
        val input: TransactionAlertInput = alertInput(alert)
        val taught: com.ftracker.mobile.core.transactions.ParsedTransaction =
            UserTemplateMatcher.parseTaught(input, alert.normalizedText, spans) ?: return false
        val nowEpochMs: Long = clock.millis()
        val saved: Boolean = database.withTransaction {
            templateDao.insert(
                UserAlertTemplateEntity(
                    id = UUID.randomUUID().toString(),
                    sender = UserTemplateMatcher.normalizeSender(alert.title),
                    template = templateText,
                    createdAtEpochMs = nowEpochMs,
                    updatedAtEpochMs = nowEpochMs,
                    deletedAtEpochMs = null
                )
            )
            val result: TransactionParseResult = TransactionParseResult(
                normalizedText = alert.normalizedText,
                isFinancialCandidate = true,
                transaction = taught,
                matchedPatternId = UserTemplateMatcher.PATTERN_ID
            )
            val persisted: Boolean = persistParsedResult(
                alert = alert,
                result = result,
                occurredAtEpochMs = taught.occurredAtEpochMs ?: alert.postedAtEpochMs,
                nowEpochMs = nowEpochMs
            )
            if (persisted) {
                dao.markAlertParsed(alert.id, result.matchedPatternId)
            }
            persisted
        }
        if (saved) {
            reparseUnmatchedAlerts()
        }
        return saved
    }

    override suspend fun backfillCaptureMetadata(): Int {
        val parser: RegexTransactionParser = RegexTransactionParser()
        var total: Int = 0
        var afterId: String = ""
        while (true) {
            val ids: List<String> = factDao.idsMissingFacts(afterId, 200)
            if (ids.isEmpty()) break
            afterId = ids.last()
            for (transactionId in ids) {
                val transaction: TransactionEntity = dao.findTransactionById(transactionId) ?: continue
                val alert: CapturedAlertEntity = dao.findAlertById(transaction.sourceAlertId) ?: continue
                val input: TransactionAlertInput = TransactionAlertInput(
                    sourceId = alert.notificationKey,
                    sourcePackage = alert.sourcePackage,
                    title = alert.title,
                    text = alert.text,
                    postedAtEpochMs = alert.postedAtEpochMs
                )
                val parsed: ParsedTransaction = parser.parseResult(input).transaction ?: continue
                val inserted: Long = factDao.insert(buildTransactionFact(alert, parsed))
                if (inserted != -1L) total += 1
            }
        }
        return total
    }

    private suspend fun filledMerchantName(
        parsedMerchant: String?,
        keys: List<com.ftracker.mobile.core.transactions.IdentifierKey>,
        counterparty: CounterpartyEntity?
    ): String? {
        val vpa: String? = keys.firstOrNull { key ->
            key.idType == CounterpartyIdentifiers.VPA
        }?.value
        if (counterparty != null && !vpa.isNullOrBlank()) {
            val aliases: List<String> = counterpartyDao.listIdentifiers(counterparty.id)
                .filter { identifier -> identifier.idType == CounterpartyIdentifiers.NAME_ALIAS }
                .map { identifier -> identifier.normalizedValue } + listOfNotNull(parsedMerchant)
            if (CounterpartyIdentifiers.shouldFillLinkedMerchant(parsedMerchant, vpa, aliases)) {
                return counterparty.displayName
            }
        }
        if (counterparty != null && CounterpartyIdentifiers.looksLikeVpaMerchant(parsedMerchant, vpa)) {
            return counterparty.displayName
        }
        return parsedMerchant ?: counterparty?.displayName
    }

    private fun buildTransactionFact(alert: CapturedAlertEntity, parsed: ParsedTransaction): TransactionFactEntity {
        val keys: List<com.ftracker.mobile.core.transactions.IdentifierKey> =
            CounterpartyIdentifiers.fromText(parsed.rawText, parsed.merchantName)
        val vpa: String? = keys.firstOrNull { it.idType == CounterpartyIdentifiers.VPA }?.value
        return TransactionFactEntity(
                id = UUID.randomUUID().toString(),
                sourceAlertId = alert.id,
                merchantRaw = parsed.merchantRaw ?: parsed.merchantName,
                payerName = null,
                payeeVpa = vpa,
                payeeAccountMask = parsed.counterpartyAccountMask,
                payeeIfsc = null,
                payerVpa = null,
                payerAccountMask = null,
                referenceKind = referenceKind(parsed.reference, parsed.rawText),
                utr = parsed.reference?.takeIf { value: String -> isUtrReference(value, parsed.rawText) },
                rrn = null,
                orderId = null,
                gatewayDescriptor = null,
                fieldSourceJson = null
        )
    }

    private fun referenceKind(reference: String?, rawText: String): String? {
        val value: String = reference?.takeIf { token: String -> token.isNotBlank() } ?: return null
        return if (isUtrReference(value, rawText)) "UTR" else "REFERENCE"
    }

    private fun isUtrReference(reference: String, rawText: String): Boolean {
        if (reference.length == 12 && reference.all { ch: Char -> ch.isDigit() }) {
            return true
        }
        val labeled: Regex = Regex(
            """\bUTR\b(?:\s+(?:No\.?|number))?(?:\s+is)?(?:\s*[:#-]\s*|\s+)${Regex.escape(reference)}\b""",
            RegexOption.IGNORE_CASE
        )
        return labeled.containsMatchIn(rawText)
    }

    private suspend fun persistParsedResult(
        alert: CapturedAlertEntity,
        result: TransactionParseResult,
        occurredAtEpochMs: Long,
        nowEpochMs: Long
    ): Boolean {
        val parsedStatement = result.statement
        if (parsedStatement != null) {
            val account: AccountEntity = if (parsedStatement.lastDigits == null) {
                AccountMatcher.findSingleCreditCard(
                    existing = accountDao.listCaptureIdentities(),
                    bankCode = parsedStatement.sourceBankCode
                ) ?: return false
            } else {
                resolveAccount(
                    bankCode = parsedStatement.sourceBankCode,
                    instrumentType = PaymentInstrumentType.CREDIT_CARD,
                    lastDigits = parsedStatement.lastDigits,
                    nowEpochMs = nowEpochMs
                ) ?: return false
            }
            // Same bill reposted (other app, chat forward): one row. The IST due-day window also
            // catches rows saved at UTC midnight before due dates moved to IST.
            val dueDay: Pair<Long, Long> = StatementLineMatcher.istDayBounds(parsedStatement.dueDateEpochMs)
            val isKnownBill: Boolean = accountDao.countStatementsForBill(
                accountId = account.id,
                totalDueMinor = parsedStatement.totalDueMinor,
                dueFromEpochMs = dueDay.first,
                dueToEpochMs = dueDay.second
            ) > 0
            if (isKnownBill) {
                dao.dismissAlert(alertId = alert.id, dismissedAt = nowEpochMs)
                return true
            }
            val statement: CardStatementEntity = CardStatementEntity(
                id = UUID.randomUUID().toString(),
                accountId = account.id,
                sourceAlertId = alert.id,
                totalDueMinor = parsedStatement.totalDueMinor,
                minimumDueMinor = parsedStatement.minimumDueMinor,
                dueDateEpochMs = parsedStatement.dueDateEpochMs,
                statementDateEpochMs = parsedStatement.statementDateEpochMs,
                paidMinor = 0L,
                status = "OPEN",
                createdAtEpochMs = nowEpochMs,
                updatedAtEpochMs = nowEpochMs,
                deletedAtEpochMs = null
            )
            accountDao.insertStatement(statement)
            statementPaymentLinker.reallocateCard(account.id)
            if (accountDao.findStatementById(statement.id)?.status != "PAID") {
                onStatementCaptured?.invoke(statement)
            }
            dao.dismissAlert(alertId = alert.id, dismissedAt = nowEpochMs)
            return true
        }
        val parsedTransaction = result.transaction ?: return false
        val kind: CaptureKind = MoneyInSignals.classify(parsedTransaction.rawText)
        val isCardRepayment: Boolean = kind == CaptureKind.REPAYMENT &&
            parsedTransaction.type == TransactionType.CREDIT
        val account: AccountEntity? = if (parsedTransaction.instrument.lastDigits != null) {
            resolveAccount(
                bankCode = parsedTransaction.sourceBankCode,
                instrumentType = parsedTransaction.instrument.type,
                lastDigits = parsedTransaction.instrument.lastDigits,
                nowEpochMs = nowEpochMs
            )
        } else {
            AccountMatcher.findSingleAccount(accountDao.listCaptureIdentities(), parsedTransaction.sourceBankCode, parsedTransaction.instrument.type)
        }
        // Issuer email, bank SMS and bill-app confirmation of one payment: keep the first as the repayment.
        // ponytail: two real same-amount payments to one card on one IST day collapse to one; S3 links
        // repayments to statements and can split them by reference if that shows up.
        if (isCardRepayment && account != null && account.kind == "CREDIT_CARD") {
            val day: Pair<Long, Long> = StatementLineMatcher.istDayBounds(occurredAtEpochMs)
            val isKnownRepayment: Boolean = dao.countRepaymentsForCard(
                accountId = account.id,
                amountMinor = parsedTransaction.amountMinor,
                fromEpochMs = day.first,
                toEpochMs = day.second
            ) > 0
            if (isKnownRepayment) {
                dao.dismissAlert(alertId = alert.id, dismissedAt = nowEpochMs)
                return true
            }
        }
        if (kind == CaptureKind.OTHER && account != null &&
            linkOwnTransfer(account, parsedTransaction, occurredAtEpochMs, nowEpochMs)
        ) {
            dao.dismissAlert(alert.id, nowEpochMs)
            return true
        }
        val duplicateId: String? = findPossibleDuplicateId(
            reference = parsedTransaction.reference,
            type = parsedTransaction.type.name,
            amountMinor = parsedTransaction.amountMinor,
            accountId = account?.id,
            sourceBankCode = parsedTransaction.sourceBankCode,
            merchantName = parsedTransaction.merchantName,
            isTimeUnknown = parsedTransaction.isTimeUnknown,
            occurredAtEpochMs = occurredAtEpochMs
        )
        val identifierKeys: List<com.ftracker.mobile.core.transactions.IdentifierKey> =
            CounterpartyIdentifiers.fromText(parsedTransaction.rawText, parsedTransaction.merchantName)
        val fact: TransactionFactEntity = buildTransactionFact(alert, parsedTransaction)
        val isPlainDebit: Boolean = kind == CaptureKind.OTHER && parsedTransaction.type == TransactionType.DEBIT
        // A remembered own-account payee wins over a merchant learned earlier under the same name.
        val ownPayee: CounterpartyEntity? = if (isPlainDebit) {
            OwnTransferProposal.payeeKey(fact, account?.id)
                ?.let { key -> counterpartyLearner.resolve(listOf(key)) }
                ?.takeIf { it.kind == "OWN_ACCOUNT" }
        } else null
        val counterparty: CounterpartyEntity? = ownPayee ?: counterpartyLearner.resolve(identifierKeys)
        val proposedTargetId: String? = if (isPlainDebit) {
            OwnTransferProposal.propose(
                account = account,
                facts = fact,
                counterparty = counterparty,
                accounts = accountDao.listActiveAccounts()
            )
        } else null
        val transactionId: String = UUID.randomUUID().toString()
        val peer: TransferLeg? = if (
            kind == CaptureKind.OTHER && proposedTargetId == null && duplicateId == null && account != null &&
            // A debit naming a destination account is already decided by that number.
            (parsedTransaction.type == TransactionType.CREDIT || fact.payeeAccountMask == null)
        ) {
            findTransferPeer(account, parsedTransaction, transactionId, occurredAtEpochMs)
        } else null
        val transferTargetId: String? = proposedTargetId
            ?: peer?.accountId?.takeIf { parsedTransaction.type == TransactionType.DEBIT }
        val merchantName: String? = filledMerchantName(
            parsedTransaction.merchantName,
            identifierKeys,
            counterparty
        )
        dao.insertTransaction(
            TransactionEntity(
                id = transactionId,
                sourceAlertId = alert.id,
                sourceBankCode = parsedTransaction.sourceBankCode,
                type = parsedTransaction.type.name,
                amountMinor = parsedTransaction.amountMinor,
                currencyCode = parsedTransaction.currencyCode,
                channel = parsedTransaction.channel.name,
                instrumentType = parsedTransaction.instrument.type.name,
                instrumentLastDigits = parsedTransaction.instrument.lastDigits,
                merchantName = merchantName,
                reference = parsedTransaction.reference,
                availableBalanceMinor = parsedTransaction.availableBalanceMinor,
                confidence = parsedTransaction.confidence,
                occurredAtEpochMs = occurredAtEpochMs,
                createdAtEpochMs = nowEpochMs,
                updatedAtEpochMs = nowEpochMs,
                deletedAtEpochMs = null,
                isReviewed = false,
                possibleDuplicateOfId = duplicateId,
                categoryId = MoneyInSignals.categoryIdFor(kind) ?: counterparty?.defaultCategoryId,
                accountId = account?.id,
                transferCounterpartyAccountId = transferTargetId,
                tagsJson = captureTagsJson(kind),
                isTimeUnknown = parsedTransaction.isTimeUnknown,
                counterpartyId = counterparty?.id
            )
        )
        factDao.insert(fact)
        if (peer != null && account != null && parsedTransaction.type == TransactionType.CREDIT) {
            // The debit came first: propose on it. It stays unreviewed until the user approves.
            dao.findTransactionById(peer.transactionId)?.let { debit ->
                dao.setOwnTransfer(debit.id, debit.type, account.id, debit.tagsJson, debit.counterpartyId, nowEpochMs)
            }
        }
        if (transferTargetId == null &&
            MoneyInSignals.shouldAutoApprove(
                kind,
                hasAccount = account != null,
                confidence = parsedTransaction.confidence
            ) &&
            duplicateId == null
        ) {
            approveRow(transactionId, MoneyInSignals.categoryIdFor(kind))
        } else if (transferTargetId == null && duplicateId == null) {
            maybeAutoFileFamiliarSpend(
                transactionId = transactionId,
                kind = kind,
                parsedTransaction = parsedTransaction,
                account = account,
                counterparty = counterparty,
                transferTargetId = transferTargetId,
                duplicateId = duplicateId
            )
        }
        return true
    }

    private suspend fun maybeAutoFileFamiliarSpend(
        transactionId: String,
        kind: CaptureKind,
        parsedTransaction: ParsedTransaction,
        account: AccountEntity?,
        counterparty: CounterpartyEntity?,
        transferTargetId: String?,
        duplicateId: String?
    ): Unit {
        val storedMerchant: String? = dao.findTransactionById(transactionId)?.merchantName
            ?: parsedTransaction.merchantName
        val rules: List<MerchantRuleRow> = ruleStore?.listRules().orEmpty()
        val defaultCategoryId: String? = counterparty?.defaultCategoryId
            ?.takeIf { categoryId: String -> BudgetableCategories.isBudgetable(categoryId) }
        val matchedRule: MerchantRuleRow? = MerchantRuleMatcher.matchRule(
            merchantName = storedMerchant,
            rules = rules,
            counterpartyId = counterparty?.id
        )
        val categoryId: String = defaultCategoryId ?: matchedRule?.categoryId ?: return
        val priorByCounterparty: Int = if (counterparty != null && defaultCategoryId == categoryId) {
            dao.countReviewedDebitsForCounterpartyCategory(counterparty.id, categoryId)
        } else if (
            counterparty != null &&
            matchedRule?.counterpartyId == counterparty.id &&
            matchedRule.categoryId == categoryId
        ) {
            dao.countReviewedDebitsForCounterpartyCategory(counterparty.id, categoryId)
        } else {
            0
        }
        val ruleNeedle: String? = matchedRule
            ?.takeIf { rule: MerchantRuleRow ->
                defaultCategoryId == null &&
                    rule.categoryId == categoryId &&
                    rule.counterpartyId == null
            }
            ?.merchantContains
            ?.trim()
            ?.takeIf { needle: String -> needle.isNotEmpty() }
        val priorByMerchantRule: Int = if (ruleNeedle != null) {
            dao.countReviewedDebitsMatchingMerchant(categoryId, likeNeedle(ruleNeedle))
        } else {
            0
        }
        val autoCategory: String = FamiliarSpendAutoApprove.categoryToAutoFile(
            FamiliarSpendAutoApprove.Input(
                autoFileEnabled = isFamiliarAutoFileEnabled(),
                kind = kind,
                transactionType = parsedTransaction.type,
                confidence = parsedTransaction.confidence,
                duplicateOfId = duplicateId,
                transferCounterpartyAccountId = transferTargetId,
                counterpartyKind = counterparty?.kind,
                categoryId = categoryId,
                priorByCounterparty = priorByCounterparty,
                priorByMerchantRule = priorByMerchantRule,
                accountKind = account?.kind,
                creditLimitMinor = account?.creditLimitMinor,
                counterpartyAllowsAutoFile = counterparty?.isAutoApproveAllowed != false
            )
        ) ?: return
        val nowEpochMs: Long = clock.millis()
        val tagsJson: String? = TransactionTags.encode(
            TransactionTags.decode(dao.findTransactionById(transactionId)?.tagsJson) +
                FamiliarSpendAutoApprove.AUTO_FILED_TAG
        )
        dao.updateTagsJson(transactionId, tagsJson, nowEpochMs)
        // Not approve(): the user did not do this, so it must not count as "approved today".
        if (approveRow(transactionId, autoCategory)) {
            learnCounterparty(transactionId, autoCategory)
        }
    }

    private fun isOwnBankAccount(account: AccountEntity): Boolean =
        account.isOwnAccount && account.isApproved && !account.isArchived && account.deletedAtEpochMs == null &&
            account.kind in setOf("BANK", "DEBIT_CARD")

    private suspend fun findTransferPeer(
        account: AccountEntity,
        leg: ParsedTransaction,
        transactionId: String,
        occurredAtEpochMs: Long
    ): TransferLeg? {
        val nonTransferChannels: Set<String> = setOf("CARD", "POS", "ATM")
        if (!isOwnBankAccount(account) || leg.channel.name in nonTransferChannels || leg.type == TransactionType.TRANSFER) {
            return null
        }
        val isDebit: Boolean = leg.type == TransactionType.DEBIT
        val day: Pair<Long, Long> = StatementLineMatcher.istDayBounds(occurredAtEpochMs)
        val ownIds: Set<String> = accountDao.listActiveAccounts().filter(::isOwnBankAccount).map { it.id }.toSet()
        val others: List<TransferLeg> = dao.listPossibleDuplicateCandidates(
            amountMinor = leg.amountMinor,
            type = if (isDebit) TransactionType.CREDIT.name else TransactionType.DEBIT.name,
            fromEpochMs = day.first,
            toEpochMs = day.second,
            excludeId = transactionId
        ).mapNotNull { row ->
            val accountId: String = row.accountId?.takeIf { it in ownIds } ?: return@mapNotNull null
            if (row.currencyCode != leg.currencyCode || row.channel in nonTransferChannels ||
                row.transferCounterpartyAccountId != null || row.possibleDuplicateOfId != null ||
                TransactionTags.decode(row.tagsJson).isNotEmpty() || (!isDebit && row.isReviewed)
            ) return@mapNotNull null
            val facts: TransactionFactEntity? = factDao.findByAlertId(row.sourceAlertId)
            if (!isDebit && facts?.payeeAccountMask != null) return@mapNotNull null
            TransferLeg(row.id, accountId, facts?.merchantRaw ?: row.merchantName, row.occurredAtEpochMs, row.isTimeUnknown)
        }
        return OwnTransferProposal.findPeer(
            TransferLeg(transactionId, account.id, leg.merchantName, occurredAtEpochMs, leg.isTimeUnknown),
            others
        )
    }

    /**
     * The user confirmed [debit] as a move to [targetId], so the receiving bank's alert still waiting in
     * Inbox is the same money. Without this, approving it would add "money in" on top of the transfer.
     */
    private suspend fun absorbCreditLeg(debit: TransactionEntity, targetId: String) {
        val sourceId: String = debit.accountId ?: return
        val day: Pair<Long, Long> = StatementLineMatcher.istDayBounds(debit.occurredAtEpochMs)
        val credits: List<TransferLeg> = dao.listPossibleDuplicateCandidates(
            amountMinor = debit.amountMinor,
            type = TransactionType.CREDIT.name,
            fromEpochMs = day.first,
            toEpochMs = day.second,
            excludeId = debit.id
        ).filter { row ->
            row.accountId == targetId && !row.isReviewed && row.currencyCode == debit.currencyCode &&
                row.possibleDuplicateOfId == null && TransactionTags.decode(row.tagsJson).isEmpty()
        }.map { row ->
            val payee: String? = factDao.findByAlertId(row.sourceAlertId)?.merchantRaw ?: row.merchantName
            TransferLeg(row.id, targetId, payee, row.occurredAtEpochMs, row.isTimeUnknown)
        }
        val payee: String? = factDao.findByAlertId(debit.sourceAlertId)?.merchantRaw ?: debit.merchantName
        val credit: TransferLeg = OwnTransferProposal.findPeer(
            TransferLeg(debit.id, sourceId, payee, debit.occurredAtEpochMs, debit.isTimeUnknown),
            credits
        ) ?: return
        if (reject(credit.transactionId)) creditsAbsorbed[debit.id] = credit.transactionId
    }

    /**
     * Remembers the payee when the user files a debit as an own-account move, and forgets it when they
     * change the kind back. [before] is the row as it was before the user's action.
     */
    private suspend fun syncOwnTransferLearning(before: TransactionEntity) {
        val after: TransactionEntity = dao.findTransactionById(before.id) ?: return
        val wasTransfer: Boolean = before.type == TransactionType.TRANSFER.name ||
            MoneyKindTags.OWN_TRANSFER in TransactionTags.decode(before.tagsJson) ||
            (!before.isReviewed && before.transferCounterpartyAccountId != null)
        val isTransfer: Boolean = after.type == TransactionType.TRANSFER.name ||
            MoneyKindTags.OWN_TRANSFER in TransactionTags.decode(after.tagsJson)
        if (!wasTransfer && !isTransfer) return
        val key: IdentifierKey = OwnTransferProposal.payeeKey(
            factDao.findByAlertId(before.sourceAlertId),
            before.accountId
        ) ?: return
        val now: Long = clock.millis()
        if (!isTransfer) {
            counterpartyLearner.forgetOwnPayee(key, now)
            return
        }
        // Only a debit alert names a payee; a TRANSFER row may only move an existing link.
        if (before.type != TransactionType.DEBIT.name &&
            counterpartyDao.findByIdentifier(key.idType, key.value)?.kind != "OWN_ACCOUNT"
        ) return
        val sourceId: String = after.accountId ?: return
        val accounts: List<AccountEntity> = accountDao.listActiveAccounts()
        val targetId: String? = after.transferCounterpartyAccountId
            ?: before.transferCounterpartyAccountId
            ?: accounts.filter { isOwnBankAccount(it) && it.id != sourceId }.singleOrNull()?.id
        val target: AccountEntity = accounts.firstOrNull { it.id == targetId } ?: return
        if (target.id == sourceId || !isOwnBankAccount(target)) return
        counterpartyLearner.rememberOwnPayee(target, key, now)
    }

    override suspend fun linkOwnVpa(accountId: String, vpa: String, applyToPast: Boolean): Int {
        val normalized: String = CounterpartyIdentifiers.canonicalVpa(vpa)
        if (!normalized.contains("@")) return 0
        return database.withTransaction {
            val accounts: Map<String, AccountEntity> = accountDao.listActiveAccounts().associateBy { it.id }
            val target: AccountEntity = accounts[accountId]?.takeIf(::isOwnBankAccount) ?: return@withTransaction 0
            val now: Long = clock.millis()
            val counterpartyId: String = counterpartyLearner.rememberOwnPayee(
                target,
                IdentifierKey(CounterpartyIdentifiers.VPA, normalized),
                now
            )
            if (!applyToPast) return@withTransaction 0
            val otherKinds: Set<String> = setOf(
                MoneyInSignals.TAG_REFUND,
                MoneyInSignals.TAG_CASHBACK,
                MoneyInSignals.TAG_REPAYMENT,
                MoneyInSignals.TAG_BILL_PAYMENT,
                MoneyKindTags.INVESTMENT,
                MoneyKindTags.SPLIT_PAYBACK
            )
            var linked: Int = 0
            for (row: TransactionEntity in dao.listByVpa(normalized)) {
                val tags: List<String> = TransactionTags.decode(row.tagsJson)
                val source: AccountEntity? = row.accountId?.let { accounts[it] }
                if (row.type != TransactionType.DEBIT.name || row.accountId == target.id ||
                    source?.kind == "CREDIT_CARD" || tags.any { it in otherKinds }
                ) continue
                val targetId: String? = target.id.takeIf { source != null }
                // Reviewed rows become transfers now; Inbox rows only carry the proposal.
                val type: String = if (row.isReviewed && targetId != null) TransactionType.TRANSFER.name else row.type
                val newTags: List<String> = if (row.isReviewed) tags + MoneyKindTags.OWN_TRANSFER else tags
                dao.setOwnTransfer(row.id, type, targetId, TransactionTags.encode(newTags), counterpartyId, now)
                linked += 1
            }
            linked
        }
    }

    private fun likeNeedle(raw: String): String {
        return raw.lowercase()
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
    }

    override suspend fun approve(transactionId: String, categoryId: String?): Boolean {
        val before: TransactionEntity? = dao.findTransactionById(transactionId)
        val approved: Boolean = approveRow(transactionId, categoryId)
        if (approved && before != null) syncOwnTransferLearning(before)
        if (approved) onUserApproved(transactionId)
        if (approved && categoryId != null) learnCounterparty(transactionId, categoryId)
        return approved
    }

    private suspend fun approveRow(transactionId: String, categoryId: String?): Boolean {
        val row: TransactionEntity = dao.findTransactionById(transactionId) ?: return false
        val wasUpdated: Boolean = dao.approve(
            id = transactionId,
            updatedAt = clock.millis(),
            categoryId = categoryForApprove(
                existingCategoryId = categoryId ?: row.categoryId,
                merchantName = row.merchantName,
                counterpartyId = row.counterpartyId
            )
        ) > 0
        if (wasUpdated) {
            approveLinkedAccount(transactionId)
            relinkCardPayments(dao.findTransactionById(transactionId))
        }
        return wasUpdated
    }

    private suspend fun learnCounterparty(transactionId: String, userCategoryId: String?) {
        val row: TransactionEntity = dao.findTransactionById(transactionId) ?: return
        if (row.type == TransactionType.TRANSFER.name) return
        val tags: List<String> = TransactionTags.decode(row.tagsJson)
        if (tags.any { it in setOf("refund", "cashback", "repayment", "bill_payment", MoneyKindTags.OWN_TRANSFER) }) return
        val merchant: String = row.merchantName?.trim()?.ifBlank { null } ?: return
        val alertText: String? = dao.findAlertById(row.sourceAlertId)?.normalizedText
        val learnedCategoryId: String? = userCategoryId?.takeIf { BudgetableCategories.isBudgetable(it) }
        counterpartyLearner.learn(transactionId, merchant, learnedCategoryId, CounterpartyIdentifiers.fromText(alertText, merchant), clock.millis())
    }

    override suspend fun creditCardNeedingLimit(transactionId: String): String? {
        val transaction: TransactionEntity = dao.findTransactionById(transactionId) ?: return null
        val account: AccountEntity = transaction.accountId?.let { id -> accountDao.findAccountById(id) } ?: return null
        if (account.deletedAtEpochMs != null) {
            return null
        }
        return account.id.takeIf { account.kind == "CREDIT_CARD" && !AccountApproval.canApprove(account.kind, account.creditLimitMinor) }
    }

    override suspend fun setCreditLimit(accountId: String, creditLimitMinor: Long): Boolean {
        val account: AccountEntity = accountDao.findAccountById(accountId) ?: return false
        if (account.kind != "CREDIT_CARD" || !AccountApproval.canApprove(account.kind, creditLimitMinor)) {
            return false
        }
        return database.withTransaction {
            val updatedAt: Long = clock.millis()
            val updated: Boolean = accountDao.updateCreditLimit(
                id = accountId,
                creditLimitMinor = creditLimitMinor,
                updatedAt = updatedAt
            ) > 0
            if (updated) {
                accountDao.markAccountApproved(id = accountId, updatedAt = updatedAt)
            }
            updated
        }
    }

    override suspend fun editAndApprove(update: TransactionCandidateUpdate): Boolean {
        val existing: TransactionEntity? = dao.findTransactionById(update.transactionId)
        val nowEpochMs: Long = clock.millis()
        if (update.occurredAtEpochMs?.let { occurredAtEpochMs ->
                TransactionOccurrenceDate.isAfterToday(occurredAtEpochMs, nowEpochMs)
            } == true
        ) {
            return false
        }
        val updatedAtEpochMs: Long = existing?.updatedAtEpochMs?.let { previousUpdatedAtEpochMs ->
            if (previousUpdatedAtEpochMs == Long.MAX_VALUE) {
                previousUpdatedAtEpochMs
            } else {
                maxOf(nowEpochMs, previousUpdatedAtEpochMs + 1L)
            }
        } ?: nowEpochMs
        val wasUpdated: Boolean = dao.editAndApprove(
            id = update.transactionId,
            amountMinor = update.amountMinor,
            merchantName = update.merchantName,
            type = update.type.name,
            channel = update.channel.name,
            instrumentLastDigits = update.instrumentLastDigits,
            accountId = update.accountId,
            transferCounterpartyAccountId = update.transferCounterpartyAccountId,
            note = update.note?.trim()?.ifBlank { null },
            tagsJson = TransactionTags.encode(update.tags),
            updatedAt = updatedAtEpochMs,
            categoryId = categoryForApprove(
                existingCategoryId = update.categoryId ?: existing?.categoryId,
                merchantName = update.merchantName
            ),
            occurredAtEpochMs = update.occurredAtEpochMs
        ) > 0
        if (wasUpdated) {
            val accountId: String? = update.accountId
                ?: dao.findTransactionById(update.transactionId)?.accountId
            approveAccountIfAllowed(accountId)
            relinkCardPayments(existing, dao.findTransactionById(update.transactionId))
            val wasKnownPayee: Boolean = existing != null &&
                OwnTransferProposal.payeeKey(factDao.findByAlertId(existing.sourceAlertId), existing.accountId)
                    ?.let { key -> counterpartyDao.findByIdentifier(key.idType, key.value)?.kind == "OWN_ACCOUNT" } == true
            if (existing != null) syncOwnTransferLearning(existing)
            if (existing?.isReviewed == false && existing.type == TransactionType.DEBIT.name &&
                update.type == TransactionType.TRANSFER
            ) {
                debitsFiledAsTransfer[update.transactionId] = existing
                // Undo must not forget a payee the user had already taught us.
                if (wasKnownPayee) knownPayeeApprovals.add(update.transactionId) else knownPayeeApprovals.remove(update.transactionId)
                update.transferCounterpartyAccountId?.let { targetId -> absorbCreditLeg(existing, targetId) }
            }
            learnCounterparty(update.transactionId, update.categoryId)
            if (existing?.isReviewed == false) onUserApproved(update.transactionId)
        }
        return wasUpdated
    }

    override suspend fun createManual(create: ManualTransactionCreate): TransactionSyncItem {
        require(create.amountMinor > 0L) { "amountMinor must be > 0" }
        val nowEpochMs: Long = clock.millis()
        val occurredAtEpochMs: Long = create.occurredAtEpochMs ?: nowEpochMs
        val account: AccountEntity? = create.accountId?.let { accountId ->
            accountDao.findAccountById(accountId)?.takeIf { row -> row.deletedAtEpochMs == null }
                ?: throw IllegalArgumentException("accountId not found")
        }
        val transferTargetId: String? = create.transferCounterpartyAccountId?.also { targetId ->
            require(targetId != account?.id) { "transfer accounts must differ" }
            val target: AccountEntity? = accountDao.findAccountById(targetId)
            require(target != null && target.deletedAtEpochMs == null) { "transferCounterpartyAccountId not found" }
        }
        val alertId: String = UUID.randomUUID().toString()
        val transactionId: String = UUID.randomUUID().toString()
        val fingerprint: String = "$MANUAL_FINGERPRINT_PREFIX$transactionId"
        val merchant: String? = create.merchantName?.trim()?.ifBlank { null }
        val description: String = merchant ?: "Manual"
        database.withTransaction {
            dao.insertAlert(
                CapturedAlertEntity(
                    id = alertId,
                    fingerprint = fingerprint,
                    notificationKey = fingerprint,
                    sourcePackage = MANUAL_SOURCE_PACKAGE,
                    title = ManualTransactionTitle.forType(create.type),
                    text = description,
                    normalizedText = description,
                    postedAtEpochMs = occurredAtEpochMs,
                    firstSeenAtEpochMs = nowEpochMs,
                    lastSeenAtEpochMs = nowEpochMs,
                    parserVersion = MANUAL_PARSER_VERSION,
                    hasParsedTransaction = true
                )
            )
            dao.insertTransaction(
                TransactionEntity(
                    id = transactionId,
                    sourceAlertId = alertId,
                    sourceBankCode = account?.bankCode,
                    type = create.type.name,
                    amountMinor = create.amountMinor,
                    currencyCode = "INR",
                    channel = create.channel.name,
                    instrumentType = account?.kind ?: PaymentInstrumentType.UNKNOWN.name,
                    instrumentLastDigits = create.instrumentLastDigits
                        ?: account?.lastDigits,
                    merchantName = merchant,
                    reference = null,
                    availableBalanceMinor = null,
                    confidence = 1.0,
                    occurredAtEpochMs = occurredAtEpochMs,
                    createdAtEpochMs = nowEpochMs,
                    updatedAtEpochMs = nowEpochMs,
                    deletedAtEpochMs = null,
                    isReviewed = true,
                    possibleDuplicateOfId = null,
                    categoryId = create.categoryId,
                    accountId = account?.id,
                    transferCounterpartyAccountId = transferTargetId,
                    note = create.note?.trim()?.ifBlank { null },
                    tagsJson = TransactionTags.encode(create.tags)
                )
            )
        }
        val row: TransactionEntity = dao.findTransactionById(transactionId)
            ?: throw IllegalStateException("manual transaction missing after insert")
        relinkCardPayments(row)
        return TransactionSyncItem(
            id = row.id,
            sourceBankCode = row.sourceBankCode,
            type = row.type,
            amountMinor = row.amountMinor,
            currencyCode = row.currencyCode,
            channel = row.channel,
            instrumentType = row.instrumentType,
            instrumentLastDigits = row.instrumentLastDigits,
            merchantName = row.merchantName,
            reference = row.reference,
            availableBalanceMinor = row.availableBalanceMinor,
            occurredAtEpochMs = row.occurredAtEpochMs,
            createdAtEpochMs = row.createdAtEpochMs,
            updatedAtEpochMs = row.updatedAtEpochMs,
            deletedAtEpochMs = row.deletedAtEpochMs,
            categoryId = row.categoryId,
            accountId = row.accountId,
            transferCounterpartyAccountId = row.transferCounterpartyAccountId,
            descriptionRaw = description,
            note = row.note,
            tags = TransactionTags.decode(row.tagsJson)
        )
    }

    private suspend fun categoryForApprove(
        existingCategoryId: String?,
        merchantName: String?,
        counterpartyId: String? = null
    ): String? {
        if (existingCategoryId != null) {
            return existingCategoryId
        }
        val rules: List<MerchantRuleRow> = ruleStore?.listRules().orEmpty()
        return MerchantRuleMatcher.matchCategory(merchantName, rules, counterpartyId)
    }

    override suspend fun unapprove(transactionId: String): Boolean {
        val row: TransactionEntity = dao.findTransactionById(transactionId) ?: return false
        val duplicateId: String? = findPossibleDuplicateId(
            reference = row.reference,
            type = row.type,
            amountMinor = row.amountMinor,
            accountId = row.accountId,
            sourceBankCode = row.sourceBankCode,
            merchantName = row.merchantName,
            isTimeUnknown = row.isTimeUnknown,
            occurredAtEpochMs = row.occurredAtEpochMs,
            excludeId = row.id
        )
        val wasUnapproved: Boolean = dao.unapproveWithDuplicate(
            id = transactionId,
            duplicateId = duplicateId,
            updatedAt = clock.millis()
        ) > 0
        if (wasUnapproved) {
            val existingTags: List<String> = TransactionTags.decode(row.tagsJson)
            val remainingTags: List<String> = existingTags
                .filter { tag: String -> tag != FamiliarSpendAutoApprove.AUTO_FILED_TAG }
            if (remainingTags.size != existingTags.size) {
                dao.updateTagsJson(
                    id = transactionId,
                    tagsJson = TransactionTags.encode(remainingTags),
                    updatedAt = clock.millis()
                )
            }
            relinkCardPayments(row)
            // Undo of "my own transfer": the Inbox row goes back to the debit it was.
            debitsFiledAsTransfer.remove(transactionId)?.let { before ->
                dao.setOwnTransfer(
                    before.id,
                    before.type,
                    before.transferCounterpartyAccountId,
                    before.tagsJson,
                    before.counterpartyId,
                    clock.millis()
                )
                if (!knownPayeeApprovals.remove(transactionId)) syncOwnTransferLearning(row)
            }
            creditsAbsorbed.remove(transactionId)?.let { creditId -> unreject(creditId) }
        }
        return wasUnapproved
    }

    override suspend fun reject(transactionId: String): Boolean {
        val deletedAt: Long = clock.millis()
        val wasRejected: Boolean = dao.reject(id = transactionId, deletedAt = deletedAt) > 0
        if (wasRejected) {
            dao.clearDuplicateLinksTo(transactionId)
            val transaction: TransactionEntity? = dao.findTransactionById(transactionId)
            if (transaction != null) {
                onUserRemoved(listOf(transaction.sourceAlertId))
                dao.dismissAlert(alertId = transaction.sourceAlertId, dismissedAt = deletedAt)
            }
            relinkCardPayments(transaction)
        }
        return wasRejected
    }

    override suspend fun unreject(transactionId: String): Boolean {
        val transaction: TransactionEntity = dao.findTransactionById(transactionId) ?: return false
        val wasRestored: Boolean = dao.restoreRejected(
            id = transactionId,
            updatedAt = clock.millis()
        ) > 0
        if (wasRestored) {
            dao.undismissAlert(alertId = transaction.sourceAlertId)
            relinkCardPayments(transaction)
        }
        return wasRestored
    }

    override suspend fun findTransaction(transactionId: String): TransactionEntity? =
        dao.findTransactionById(transactionId)

    override suspend fun markNotDuplicate(transactionId: String): String? {
        val twinId: String = dao.findTransactionById(transactionId)?.possibleDuplicateOfId ?: return null
        return twinId.takeIf { dao.clearPossibleDuplicate(transactionId) > 0 }
    }

    override suspend fun restorePossibleDuplicate(transactionId: String, duplicateOfId: String): Boolean {
        return dao.restorePossibleDuplicate(transactionId, duplicateOfId) > 0
    }

    override suspend fun dismiss(alertId: String): Boolean {
        val dismissedAt: Long = clock.millis()
        // Recorded first so the count is right when Room emits the dismissal.
        onUserRemoved(listOf(alertId))
        return dao.dismissAlert(alertId = alertId, dismissedAt = dismissedAt) > 0
    }

    override suspend fun undismiss(alertId: String): Boolean {
        return dao.undismissAlert(alertId = alertId) > 0
    }

    override suspend fun clearInbox(): Int {
        val dismissedAt: Long = clock.millis()
        onUserRemoved(dao.listUndismissedAlertIds())
        return dao.dismissAllAlerts(dismissedAt = dismissedAt)
    }

    override suspend fun listTransactionsForSync(
        cursor: TransactionSyncCursor,
        limit: Int
    ): TransactionSyncPage {
        val rows: List<TransactionSyncRow> = dao.listTransactionsForSync(
            afterUpdatedAtEpochMs = cursor.updatedAtEpochMs,
            afterId = cursor.id,
            limit = limit
        )
        val items: List<TransactionSyncItem> = rows.map { row -> mapSyncItem(row) }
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
        return TransactionSyncPage(items = items, nextCursor = nextCursor)
    }

    override suspend fun listCounterpartiesForSync(
        cursor: TransactionSyncCursor,
        limit: Int
    ): CounterpartySyncPage {
        val rows = counterpartyDao.listCounterparties(
            afterUpdatedAtEpochMs = cursor.updatedAtEpochMs,
            afterId = cursor.id,
            limit = limit
        )
        val items: List<CounterpartySyncItem> = rows.map { row ->
            CounterpartySyncItem(
                id = row.id,
                kind = row.kind,
                displayName = row.displayName,
                defaultCategoryId = row.defaultCategoryId,
                identifiers = counterpartyDao.listIdentifiers(row.id).map { identifier ->
                    CounterpartyIdentifierSyncItem(
                        id = identifier.id,
                        idType = identifier.idType,
                        normalizedValue = identifier.normalizedValue,
                        source = identifier.source,
                        confidence = identifier.confidence,
                        lastSeenAtEpochMs = identifier.lastSeenAtEpochMs
                    )
                },
                updatedAtEpochMs = row.updatedAtEpochMs,
                deletedAtEpochMs = row.deletedAtEpochMs
            )
        }
        val nextCursor: TransactionSyncCursor? = if (items.size < limit) null else {
            items.lastOrNull()?.let { item ->
                TransactionSyncCursor(updatedAtEpochMs = item.updatedAtEpochMs, id = item.id)
            }
        }
        return CounterpartySyncPage(items = items, nextCursor = nextCursor)
    }

    override suspend fun updateCategoryIfNewer(update: CategorySyncUpdate): SyncMutationResult {
        val affectedRows: Int = dao.updateCategoryIfNewer(
            id = update.transactionId,
            categoryId = update.categoryId,
            incomingUpdatedAtEpochMs = update.updatedAtEpochMs
        )
        if (affectedRows > 0) {
            return SyncMutationResult.Applied(updatedAtEpochMs = update.updatedAtEpochMs)
        }
        return classifyFailedMutation(transactionId = update.transactionId, requireActiveReviewed = true)
    }

    override suspend fun updateAnnotationsIfNewer(update: AnnotationsSyncUpdate): SyncMutationResult {
        val before: TransactionEntity? = dao.findTransactionById(update.transactionId)
        val affectedRows: Int = dao.updateAnnotationsIfNewer(
            id = update.transactionId,
            note = update.note,
            tagsJson = TransactionTags.encode(update.tags),
            incomingUpdatedAtEpochMs = update.updatedAtEpochMs
        )
        if (affectedRows > 0) {
            relinkCardPayments(dao.findTransactionById(update.transactionId))
            if (before != null) syncOwnTransferLearning(before)
            return SyncMutationResult.Applied(updatedAtEpochMs = update.updatedAtEpochMs)
        }
        return classifyFailedMutation(transactionId = update.transactionId, requireActiveReviewed = true)
    }

    override suspend fun importStatementTransactions(request: StatementImportRequest): StatementImportResult {
        val account: AccountEntity = accountDao.findAccountById(request.accountId)
            ?: throw IllegalArgumentException("accountId not found")
        require(account.deletedAtEpochMs == null) { "accountId not found" }
        val rewards: StatementRewards? = request.rewards
        if (rewards != null) {
            require(account.kind == "CREDIT_CARD") { "rewards are only accepted for a credit card" }
            require(request.statementFromEpochMs != null && request.statementToEpochMs != null) {
                "rewards need statementFromEpochMs and statementToEpochMs"
            }
            StatementSummaries.validate(rewards)
        }
        val nowEpochMs: Long = clock.millis()
        var inserted: Int = 0
        var matched: Int = 0
        var skippedDuplicate: Int = 0
        val duplicateIds: MutableList<String> = mutableListOf()
        val matchedIds: MutableList<String> = mutableListOf()
        val missed: MutableList<StatementImportMiss> = mutableListOf()
        val (windowFromMs: Long, windowToMs: Long) = reconcileWindow(request)
        database.withTransaction {
            val candidates: MutableList<StatementLineMatcher.Candidate> =
                loadReconcileCandidates(
                    accountId = request.accountId,
                    fromEpochMs = windowFromMs,
                    toEpochMs = windowToMs,
                    transactions = request.transactions
                )
            for (txn: StatementImportTxn in request.transactions) {
                val fingerprint: String = createStatementFingerprint(
                    sourceBankCode = request.sourceBankCode,
                    txn = txn
                )
                val existingAlert: CapturedAlertEntity? = dao.findAlertByFingerprint(fingerprint)
                if (existingAlert != null) {
                    skippedDuplicate += 1
                    val existingTxn: TransactionEntity? = dao.findTransactionBySourceAlertId(existingAlert.id)
                    if (existingTxn != null) {
                        duplicateIds.add(existingTxn.id)
                    }
                    continue
                }
                val outcome: StatementLineMatcher.Outcome = StatementLineMatcher.match(
                    type = txn.type,
                    amountMinor = txn.amountMinor,
                    reference = txn.reference,
                    accountId = request.accountId,
                    occurredAtEpochMs = txn.occurredAtEpochMs,
                    candidates = candidates
                )
                when (outcome) {
                    is StatementLineMatcher.Outcome.Matched -> {
                        matched += 1
                        matchedIds.add(outcome.transactionId)
                        candidates.removeAll { candidate -> candidate.id == outcome.transactionId }
                        counterpartyLearner.learnFromStatement(
                            outcome.transactionId,
                            txn.descriptionRaw,
                            nowEpochMs
                        )
                        continue
                    }
                    StatementLineMatcher.Outcome.Miss -> Unit
                }
                val alertId: String = UUID.randomUUID().toString()
                val description: String = txn.descriptionRaw.trim().ifBlank { "${txn.type} ${txn.amountMinor}" }
                dao.insertAlert(
                    CapturedAlertEntity(
                        id = alertId,
                        fingerprint = fingerprint,
                        notificationKey = fingerprint,
                        sourcePackage = statementImportPackage(request.sourceBankCode),
                        title = "${request.sourceBankCode} statement import",
                        text = description,
                        normalizedText = description,
                        postedAtEpochMs = txn.occurredAtEpochMs,
                        firstSeenAtEpochMs = nowEpochMs,
                        lastSeenAtEpochMs = nowEpochMs,
                        parserVersion = STATEMENT_IMPORT_PARSER_VERSION,
                        hasParsedTransaction = true
                    )
                )
                val transactionId: String = UUID.randomUUID().toString()
                dao.insertTransaction(
                    TransactionEntity(
                        id = transactionId,
                        sourceAlertId = alertId,
                        sourceBankCode = request.sourceBankCode,
                        type = txn.type,
                        amountMinor = txn.amountMinor,
                        currencyCode = txn.currencyCode,
                        channel = txn.channel,
                        instrumentType = txn.instrumentType,
                        instrumentLastDigits = txn.instrumentLastDigits,
                        merchantName = txn.merchantName,
                        reference = txn.reference,
                        availableBalanceMinor = txn.availableBalanceMinor,
                        confidence = 1.0,
                        occurredAtEpochMs = txn.occurredAtEpochMs,
                        createdAtEpochMs = nowEpochMs,
                        updatedAtEpochMs = nowEpochMs,
                        deletedAtEpochMs = null,
                        isReviewed = true,
                        possibleDuplicateOfId = null,
                        categoryId = null,
                        accountId = request.accountId,
                        transferCounterpartyAccountId = null,
                        tagsJson = statementOnlyTagsJson(description),
                        isTimeUnknown = true
                    )
                )
                inserted += 1
                if (missed.size < MAX_MISSED_DESCRIPTIONS) {
                    missed.add(
                        StatementImportMiss(
                            descriptionRaw = description,
                            amountMinor = txn.amountMinor,
                            type = txn.type,
                            occurredAtEpochMs = txn.occurredAtEpochMs
                        )
                    )
                }
            }
            if (rewards != null && request.statementFromEpochMs != null && request.statementToEpochMs != null) {
                val upsert: StatementSummaryUpsert = StatementSummaries.upsert(
                    existing = accountDao.findStatementSummary(request.accountId, request.statementToEpochMs),
                    accountId = request.accountId,
                    sourceBankCode = request.sourceBankCode,
                    periodStartEpochMs = request.statementFromEpochMs,
                    periodEndEpochMs = request.statementToEpochMs,
                    rewards = rewards,
                    nowEpochMs = nowEpochMs,
                    newId = { UUID.randomUUID().toString() }
                )
                upsert.newRewardEntry?.let { entry: RewardEntryEntity -> accountDao.insertRewardEntry(entry) }
                accountDao.upsertStatementSummary(upsert.summary)
            }
        }
        return StatementImportResult(
            inserted = inserted,
            matched = matched,
            skippedDuplicate = skippedDuplicate,
            duplicateIds = duplicateIds,
            matchedIds = matchedIds,
            missed = missed
        )
    }

    override suspend fun softDeleteIfNewer(update: DeleteSyncUpdate): SyncMutationResult {
        val affectedRows: Int = dao.softDeleteIfNewer(
            id = update.transactionId,
            incomingUpdatedAtEpochMs = update.updatedAtEpochMs
        )
        if (affectedRows > 0) {
            relinkCardPayments(dao.findTransactionById(update.transactionId))
            return SyncMutationResult.Applied(updatedAtEpochMs = update.updatedAtEpochMs)
        }
        return classifyFailedMutation(transactionId = update.transactionId, requireActiveReviewed = false)
    }

    override suspend fun restoreDeleted(transactionId: String): Boolean {
        val existing: TransactionEntity = dao.findTransactionById(transactionId) ?: return false
        // Strictly newer than the delete even when undo lands in the same millisecond (LWW).
        val updatedAt: Long = maxOf(clock.millis(), existing.updatedAtEpochMs + 1L)
        val restored: Boolean = dao.restoreDeletedReviewed(id = transactionId, updatedAt = updatedAt) > 0
        if (restored) {
            relinkCardPayments(dao.findTransactionById(transactionId))
        }
        return restored
    }

    private suspend fun resolveImportedAccount(csvAccountId: String, row: CsvTransactionRow): String? {
        accountDao.findAccountById(csvAccountId)?.let { existing -> return existing.id }
        val kind: String = AccountMatcher.kindFromInstrumentName(row.instrumentType)
        val lastDigits: String? = usableLastDigits(row.instrumentLastDigits)
        val matched: AccountEntity? = if (lastDigits != null) {
            accountDao.findByMatchKey(kind = kind, bankCode = row.sourceBankCode, lastDigits = lastDigits)
        } else {
            null
        }
        if (matched != null) {
            return matched.id
        }
        val nowEpochMs: Long = clock.millis()
        val displayName: String = row.accountName
            ?: AccountMatcher.defaultDisplayName(row.sourceBankCode, kind, lastDigits)
        accountDao.insertAccount(
            AccountEntity(
                id = csvAccountId,
                displayName = displayName,
                kind = kind,
                bankCode = row.sourceBankCode,
                lastDigits = lastDigits,
                currencyCode = "INR",
                creditLimitMinor = null,
                rewardBaseBps = null,
                rewardCategoryJson = null,
                colorHex = CardLook.leastUsed(
                    accountDao.listCaptureIdentities().map { row -> CardLook.of(row.colorHex, row.id) }
                ).hex,
                isArchived = false,
                isApproved = kind != "CREDIT_CARD",
                createdAtEpochMs = nowEpochMs,
                updatedAtEpochMs = nowEpochMs,
                deletedAtEpochMs = null
            )
        )
        return accountDao.findAccountById(csvAccountId)?.id
            ?: accountDao.findByMatchKey(kind = kind, bankCode = row.sourceBankCode, lastDigits = lastDigits)?.id
    }

    private suspend fun insertUnmatchedAlert(row: CsvUnmatchedAlertRow): Boolean {
        val fingerprint: String = AlertFingerprint.create(
            sourcePackage = row.sourcePackage,
            notificationKey = row.notificationKey,
            title = row.title,
            text = row.normalizedText
        )
        if (dao.findAlertByFingerprint(fingerprint) != null) {
            return false
        }
        val inserted: Long = dao.insertAlert(
            CapturedAlertEntity(
                id = row.id,
                fingerprint = fingerprint,
                notificationKey = row.notificationKey,
                sourcePackage = row.sourcePackage,
                title = row.title,
                text = row.normalizedText,
                normalizedText = row.normalizedText,
                postedAtEpochMs = row.postedAtEpochMs,
                firstSeenAtEpochMs = row.firstSeenAtEpochMs,
                lastSeenAtEpochMs = row.lastSeenAtEpochMs,
                parserVersion = row.parserVersion,
                hasParsedTransaction = false
            )
        )
        return inserted != -1L
    }

    private suspend fun ensureTransactionAlert(row: CsvTransactionRow): Boolean {
        if (dao.findAlertById(row.sourceAlertId) != null) {
            return true
        }
        val title: String = row.merchantName ?: "Imported"
        val text: String = row.rawAlertText ?: title
        val fingerprint: String = AlertFingerprint.create(
            sourcePackage = row.sourcePackage,
            notificationKey = row.notificationKey,
            title = title,
            text = text
        )
        val existingFingerprint: CapturedAlertEntity? = dao.findAlertByFingerprint(fingerprint)
        if (existingFingerprint != null) {
            return existingFingerprint.id == row.sourceAlertId
        }
        val inserted: Long = dao.insertAlert(
            CapturedAlertEntity(
                id = row.sourceAlertId,
                fingerprint = fingerprint,
                notificationKey = row.notificationKey,
                sourcePackage = row.sourcePackage,
                title = title,
                text = text,
                normalizedText = text,
                postedAtEpochMs = row.occurredAtEpochMs,
                firstSeenAtEpochMs = row.createdAtEpochMs,
                lastSeenAtEpochMs = row.updatedAtEpochMs,
                parserVersion = row.parserVersion ?: 0,
                hasParsedTransaction = true
            )
        )
        return inserted != -1L
    }

    private fun CsvTransactionRow.toEntity(accountIds: Map<String, String>): TransactionEntity {
        return TransactionEntity(
            id = id,
            sourceAlertId = sourceAlertId,
            sourceBankCode = sourceBankCode,
            type = type,
            amountMinor = amountMinor,
            currencyCode = currencyCode,
            channel = channel,
            instrumentType = instrumentType,
            instrumentLastDigits = instrumentLastDigits,
            merchantName = merchantName,
            reference = reference,
            availableBalanceMinor = availableBalanceMinor,
            confidence = confidence,
            occurredAtEpochMs = occurredAtEpochMs,
            createdAtEpochMs = createdAtEpochMs,
            updatedAtEpochMs = updatedAtEpochMs,
            deletedAtEpochMs = null,
            isReviewed = isReviewed,
            possibleDuplicateOfId = possibleDuplicateOfId,
            categoryId = categoryId,
            accountId = accountId?.let { csvId -> accountIds[csvId] },
            transferCounterpartyAccountId = transferCounterpartyAccountId?.let { csvId -> accountIds[csvId] },
            note = note,
            tagsJson = tagsJson,
            isTimeUnknown = isTimeUnknown
        )
    }

    private fun usableLastDigits(raw: String?): String? {
        if (raw.isNullOrBlank()) {
            return null
        }
        val digits: String = raw.filter(Char::isDigit)
        return when {
            digits.length >= 4 -> digits.takeLast(4)
            digits.isNotEmpty() -> digits
            else -> null
        }
    }

    private suspend fun relinkCardPayments(vararg rows: TransactionEntity?): Unit {
        statementPaymentLinker.reallocateCards(
            rows.filterNotNull().flatMap { row -> listOf(row.accountId, row.transferCounterpartyAccountId) }
        )
    }

    private suspend fun approveLinkedAccount(transactionId: String): Unit {
        approveAccountIfAllowed(dao.findTransactionById(transactionId)?.accountId)
    }

    private suspend fun approveAccountIfAllowed(accountId: String?): Unit {
        val account: AccountEntity = accountId?.let { id -> accountDao.findAccountById(id) } ?: return
        if (AccountApproval.canApprove(account.kind, account.creditLimitMinor)) {
            accountDao.markAccountApproved(id = account.id, updatedAt = clock.millis())
        }
    }

    private suspend fun resolveAccount(
        bankCode: String?,
        instrumentType: PaymentInstrumentType,
        lastDigits: String?,
        nowEpochMs: Long
    ): AccountEntity? {
        val existing: List<AccountEntity> = accountDao.listCaptureIdentities()
        val identifiers: List<AccountIdentifierEntity> = accountDao.listIdentifiers()
        if (instrumentType == PaymentInstrumentType.CARD) {
            return lastDigits?.let { AccountMatcher.findVagueCard(existing, identifiers, it) }
        }
        if (lastDigits != null) {
            AccountMatcher.findByAlias(existing, identifiers, bankCode, lastDigits)?.let { return it }
        }
        if (lastDigits != null && AccountMatcher.ambiguousSuffix(existing, bankCode, instrumentType, lastDigits)) return null
        val resolved: AccountResolveResult = AccountMatcher.resolveOrCreate(
            existing = existing,
            bankCode = bankCode,
            instrumentType = instrumentType,
            lastDigits = lastDigits,
            nowEpochMs = nowEpochMs
        )
        if (resolved.isNew) {
            val inserted: Long = accountDao.insertAccount(resolved.account)
            if (inserted == -1L) {
                val existing: AccountEntity = accountDao.findAccountByMatchKey(
                    kind = resolved.account.kind,
                    bankCode = resolved.account.bankCode,
                    lastDigits = resolved.account.lastDigits
                ) ?: error("Account identity missing after insert conflict")
                if (existing.mergedIntoAccountId != null) return null
                if (existing.deletedAtEpochMs != null) {
                    accountDao.reviveAccount(id = existing.id, updatedAt = nowEpochMs)
                    val keepsLimit: Boolean = (existing.creditLimitMinor ?: 0L) > 0L
                    return existing.copy(
                        deletedAtEpochMs = null,
                        isApproved = keepsLimit,
                        updatedAtEpochMs = nowEpochMs
                    )
                }
                return existing
            }
        } else if (resolved.shouldPersist) {
            val changed: Int = accountDao.updateAccountKind(
                id = resolved.account.id,
                kind = resolved.account.kind,
                displayName = resolved.account.displayName,
                lastDigits = resolved.account.lastDigits,
                updatedAt = nowEpochMs
            )
            if (changed == 0) return null
        }
        return resolved.account
    }

    private suspend fun classifyFailedMutation(
        transactionId: String,
        requireActiveReviewed: Boolean
    ): SyncMutationResult {
        val existing: TransactionEntity = dao.findTransactionById(transactionId)
            ?: return SyncMutationResult.NotFound
        if (requireActiveReviewed && (existing.deletedAtEpochMs != null || !existing.isReviewed)) {
            return SyncMutationResult.NotReviewable
        }
        return SyncMutationResult.Conflict(currentUpdatedAtEpochMs = existing.updatedAtEpochMs)
    }

    private fun mapSyncItem(row: TransactionSyncRow): TransactionSyncItem {
        return TransactionSyncItem(
            id = row.id,
            sourceBankCode = row.sourceBankCode,
            type = row.type,
            amountMinor = row.amountMinor,
            currencyCode = row.currencyCode,
            channel = row.channel,
            instrumentType = row.instrumentType,
            instrumentLastDigits = row.instrumentLastDigits,
            merchantName = row.merchantName,
            reference = row.reference,
            availableBalanceMinor = row.availableBalanceMinor,
            occurredAtEpochMs = row.occurredAtEpochMs,
            createdAtEpochMs = row.createdAtEpochMs,
            updatedAtEpochMs = row.updatedAtEpochMs,
            deletedAtEpochMs = row.deletedAtEpochMs,
            categoryId = row.categoryId,
            accountId = row.accountId,
            transferCounterpartyAccountId = row.transferCounterpartyAccountId,
            descriptionRaw = row.descriptionRaw?.trim()?.ifBlank { null },
            note = row.note?.trim()?.ifBlank { null },
            tags = TransactionTags.decode(row.tagsJson),
            isPossibleDuplicate = row.possibleDuplicateOfId != null,
            counterpartyId = row.counterpartyId
        )
    }

    private suspend fun linkOwnTransfer(account: AccountEntity, leg: ParsedTransaction, occurred: Long, now: Long): Boolean {
        if (!account.isOwnAccount || !account.isApproved || account.isArchived || account.kind !in setOf("BANK", "DEBIT_CARD") ||
            leg.channel.name !in setOf("IMPS", "NEFT", "UPI") || leg.type == TransactionType.TRANSFER
        ) return false
        val reference: String = PossibleDuplicateMatcher.validReference(leg.reference) ?: return false
        val (start, end) = StatementLineMatcher.istDayBounds(occurred)
        val window: Long = PossibleDuplicateMatcher.REFERENCE_WINDOW_MS
        val first: TransactionEntity = dao.transferEvidence(reference, leg.amountMinor, leg.currencyCode,
            leg.channel.name, start - window, end + window).singleOrNull() ?: return false
        val incomingDebit: Boolean = leg.type == TransactionType.DEBIT
        if (first.type == "TRANSFER") {
            return account.id == (if (incomingDebit) first.accountId else first.transferCounterpartyAccountId)
        }
        val other: String = first.accountId ?: return false
        if (accountDao.findAccountById(other)?.isOwnAccount == false) return false
        if (other == account.id || first.type != (if (incomingDebit) "CREDIT" else "DEBIT") ||
            first.possibleDuplicateOfId != null || TransactionTags.decode(first.tagsJson).isNotEmpty()
        ) return false
        dao.recordOwnTransfer(first.id, if (incomingDebit) account.id else other, if (incomingDebit) other else account.id,
            if (incomingDebit) leg.instrument.type.name else first.instrumentType,
            if (incomingDebit) leg.instrument.lastDigits else first.instrumentLastDigits,
            if (incomingDebit) leg.sourceBankCode else first.sourceBankCode,
            if (incomingDebit) leg.availableBalanceMinor else first.availableBalanceMinor, now)
        return true
    }

    private suspend fun findPossibleDuplicateId(
        reference: String?,
        type: String,
        amountMinor: Long,
        accountId: String?,
        sourceBankCode: String?,
        merchantName: String?,
        isTimeUnknown: Boolean,
        occurredAtEpochMs: Long,
        excludeId: String = ""
    ): String? {
        val normalizedReference: String? = PossibleDuplicateMatcher.validReference(reference)
        val dayBounds: Pair<Long, Long> = StatementLineMatcher.istDayBounds(occurredAtEpochMs)
        if (normalizedReference != null) {
            val byReference: TransactionEntity? = dao.findByReference(
                reference = normalizedReference,
                type = type,
                amountMinor = amountMinor,
                fromEpochMs = dayBounds.first - PossibleDuplicateMatcher.REFERENCE_WINDOW_MS,
                toEpochMs = dayBounds.second + PossibleDuplicateMatcher.REFERENCE_WINDOW_MS,
                excludeId = excludeId
            )
            if (byReference != null) {
                return byReference.id
            }
        }
        val candidates: List<PossibleDuplicateMatcher.Candidate> = dao.listPossibleDuplicateCandidates(
            amountMinor = amountMinor,
            type = type,
            fromEpochMs = dayBounds.first - PossibleDuplicateMatcher.WINDOW_MS,
            toEpochMs = dayBounds.second + PossibleDuplicateMatcher.WINDOW_MS,
            excludeId = excludeId
        ).map { row ->
            PossibleDuplicateMatcher.Candidate(
                id = row.id,
                accountId = row.accountId,
                sourceBankCode = row.sourceBankCode,
                merchantName = row.merchantName,
                occurredAtEpochMs = row.occurredAtEpochMs,
                isTimeUnknown = row.isTimeUnknown
            )
        }
        return PossibleDuplicateMatcher.findMatchId(
            accountId = accountId,
            sourceBankCode = sourceBankCode,
            merchantName = merchantName,
            occurredAtEpochMs = occurredAtEpochMs,
            isTimeUnknown = isTimeUnknown,
            candidates = candidates
        )
    }

    private fun mapInboxItem(
        row: CapturedAlertWithTransaction,
        accountsById: Map<String, AccountEntity>,
        twinReviewedById: Map<String, Boolean>
    ): TransactionInboxItem {
        val transaction: TransactionEntity? = row.transaction?.takeIf { entity ->
            entity.deletedAtEpochMs == null
        }
        return TransactionInboxItem(
            alertId = row.alert.id,
            transactionId = transaction?.id,
            sourcePackage = row.alert.sourcePackage,
            title = row.alert.title,
            text = row.alert.text,
            postedAtEpochMs = row.alert.postedAtEpochMs,
            occurredAtEpochMs = transaction?.occurredAtEpochMs ?: row.alert.postedAtEpochMs,
            sourceBankCode = transaction?.sourceBankCode
                ?: SenderRegistry.resolve(row.alert.title, row.alert.sourcePackage)?.bankCode,
            type = transaction?.type?.let { value ->
                runCatching { TransactionType.valueOf(value) }.getOrNull()
            },
            amountMinor = transaction?.amountMinor,
            currencyCode = transaction?.currencyCode,
            channel = transaction?.channel?.let { value ->
                runCatching { TransactionChannel.valueOf(value) }.getOrNull()
            },
            instrumentType = transaction?.instrumentType,
            instrumentLastDigits = transaction?.instrumentLastDigits,
            merchantName = transaction?.merchantName,
            reference = transaction?.reference,
            confidence = transaction?.confidence,
            isReviewed = transaction?.isReviewed == true,
            isPossibleDuplicate = transaction?.possibleDuplicateOfId != null &&
                twinReviewedById.containsKey(transaction.id),
            hasParsedTransaction = row.alert.hasParsedTransaction && transaction != null,
            categoryId = transaction?.categoryId,
            accountId = transaction?.accountId,
            accountDisplayName = transaction?.accountId?.let { id -> accountsById[id]?.displayName },
            transferCounterpartyAccountId = transaction?.transferCounterpartyAccountId,
            isTimeUnknown = transaction?.isTimeUnknown == true,
            isDuplicateOfReviewed = transaction?.id?.let { id -> twinReviewedById[id] == true } == true,
            tags = TransactionTags.decode(transaction?.tagsJson),
            note = transaction?.note,
            counterpartyId = transaction?.counterpartyId,
            payeeVpa = row.facts?.payeeVpa,
            parseReasons = row.alert.parseReasons,
            payerVpa = row.facts?.payerVpa,
            utr = row.facts?.utr,
            rrn = row.facts?.rrn,
            payeeAccountMask = row.facts?.payeeAccountMask,
            payerAccountMask = row.facts?.payerAccountMask,
            referenceKind = row.facts?.referenceKind
        )
    }

    private fun createStatementFingerprint(
        sourceBankCode: String,
        txn: StatementImportTxn
    ): String {
        val descriptionHash: String = MessageDigest.getInstance("SHA-256")
            .digest(txn.descriptionRaw.toByteArray(StandardCharsets.UTF_8))
            .joinToString(separator = "") { byte -> "%02x".format(byte) }
        val payload: String = listOf(
            "sbi-stmt",
            sourceBankCode,
            txn.reference.orEmpty(),
            txn.type,
            txn.amountMinor.toString(),
            txn.occurredAtEpochMs.toString(),
            descriptionHash
        ).joinToString(separator = "|")
        return MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(StandardCharsets.UTF_8))
            .joinToString(separator = "") { byte -> "%02x".format(byte) }
    }

    private fun statementImportPackage(sourceBankCode: String): String {
        return "statement.import.${sourceBankCode.trim().lowercase()}"
    }

    private fun captureTagsJson(kind: CaptureKind): String? {
        val tag: String = MoneyInSignals.tagFor(kind) ?: return null
        return TransactionTags.encode(listOf(tag))
    }

    private fun statementOnlyTagsJson(description: String): String? {
        return TransactionTags.encode(
            buildList {
                add(StatementLineMatcher.STATEMENT_ONLY_TAG)
                if (MoneyInSignals.isRefundText(description)) {
                    add(MoneyInSignals.TAG_REFUND)
                }
            }
        )
    }

    private fun reconcileWindow(request: StatementImportRequest): Pair<Long, Long> {
        val minOccurred: Long = request.statementFromEpochMs
            ?: request.transactions.minOf { txn -> txn.occurredAtEpochMs }
        val maxOccurred: Long = request.statementToEpochMs
            ?: request.transactions.maxOf { txn -> txn.occurredAtEpochMs }
        val fromBound: Long = StatementLineMatcher.istDayBounds(minOccurred).first
        val toBound: Long = StatementLineMatcher.istDayBounds(maxOccurred).second
        return fromBound to toBound
    }

    private suspend fun loadReconcileCandidates(
        accountId: String,
        fromEpochMs: Long,
        toEpochMs: Long,
        transactions: List<StatementImportTxn>
    ): MutableList<StatementLineMatcher.Candidate> {
        val byId: LinkedHashMap<String, StatementLineMatcher.Candidate> = linkedMapOf()
        for (row: ReconcileCandidateRow in dao.listReconcileCandidates(
            accountId = accountId,
            fromEpochMs = fromEpochMs,
            toEpochMs = toEpochMs
        )) {
            byId[row.id] = toMatcherCandidate(row)
        }
        val seenRefs: MutableSet<String> = mutableSetOf()
        for (txn: StatementImportTxn in transactions) {
            val reference: String = txn.reference?.trim().orEmpty()
            if (reference.isEmpty() || !seenRefs.add(reference)) {
                continue
            }
            val existing: TransactionEntity = dao.findByReferenceForReconcile(
                reference = reference,
                type = txn.type
            ) ?: continue
            if (byId.containsKey(existing.id)) {
                continue
            }
            val alert: CapturedAlertEntity? = dao.findAlertById(existing.sourceAlertId)
            byId[existing.id] = StatementLineMatcher.Candidate(
                id = existing.id,
                reference = existing.reference,
                type = existing.type,
                amountMinor = existing.amountMinor,
                accountId = existing.accountId,
                occurredAtEpochMs = existing.occurredAtEpochMs,
                isStatementImport = alert?.sourcePackage?.startsWith(STATEMENT_IMPORT_PACKAGE_PREFIX) == true
            )
        }
        return byId.values.toMutableList()
    }

    private suspend fun withUserTemplates(
        input: TransactionAlertInput,
        result: TransactionParseResult
    ): TransactionParseResult {
        if (result.transaction != null || result.statement != null) {
            return result
        }
        if (!result.isFinancialCandidate) {
            return result
        }
        val templates: List<UserAlertTemplate> = templateDao.listActive().map { row ->
            UserAlertTemplate(sender = row.sender, template = row.template)
        }
        val taught: ParsedTransaction = UserTemplateMatcher.match(
            input = input,
            normalizedText = result.normalizedText,
            templates = templates
        ) ?: return result
        return result.copy(
            transaction = taught,
            alertKind = com.ftracker.mobile.core.transactions.AlertKind.TRANSACTION,
            matchedPatternId = UserTemplateMatcher.PATTERN_ID
        )
    }

    private fun alertInput(alert: CapturedAlertEntity): TransactionAlertInput {
        return TransactionAlertInput(
            sourceId = alert.notificationKey,
            sourcePackage = alert.sourcePackage,
            title = alert.title,
            text = alert.text,
            postedAtEpochMs = alert.postedAtEpochMs
        )
    }

    private fun toMatcherCandidate(row: ReconcileCandidateRow): StatementLineMatcher.Candidate {
        return StatementLineMatcher.Candidate(
            id = row.id,
            reference = row.reference,
            type = row.type,
            amountMinor = row.amountMinor,
            accountId = row.accountId,
            occurredAtEpochMs = row.occurredAtEpochMs,
            isStatementImport = row.sourcePackage.startsWith(STATEMENT_IMPORT_PACKAGE_PREFIX)
        )
    }

    companion object {
        const val PARSER_VERSION: Int = 1
        // ponytail: temporary noise marker; P-C1 replaces it with a dedicated persisted kind.
        const val NOISE_PARSER_VERSION: Int = 300
        private const val STATEMENT_IMPORT_PARSER_VERSION: Int = 100
        private const val STATEMENT_IMPORT_PACKAGE_PREFIX: String = "statement.import."
        private const val MANUAL_SOURCE_PACKAGE: String = "manual.entry"
        private const val MANUAL_FINGERPRINT_PREFIX: String = "manual:"
        private const val MANUAL_PARSER_VERSION: Int = 200
        private const val CONFLICT_IGNORED: Long = -1L
        private const val MAX_MISSED_DESCRIPTIONS: Int = 50
    }
}
