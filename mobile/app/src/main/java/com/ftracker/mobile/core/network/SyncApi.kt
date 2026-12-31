package com.ftracker.mobile.core.network

import com.ftracker.mobile.feature.accounts.data.local.StatementSummaryEntity
import com.ftracker.mobile.feature.accounts.domain.AccountStatementDay
import com.ftracker.mobile.feature.accounts.domain.StatementRewards
import com.ftracker.mobile.feature.accounts.domain.AccountCreateRequest
import com.ftracker.mobile.feature.accounts.domain.AccountMetadataUpdate
import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import com.ftracker.mobile.feature.accounts.domain.AccountSyncPage
import com.ftracker.mobile.feature.accounts.domain.StatementPaymentUpdate
import com.ftracker.mobile.feature.accounts.domain.StatementSyncPage
import com.ftracker.mobile.feature.accounts.domain.DueTimeline
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetRow
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetStore
import com.ftracker.mobile.feature.budgets.domain.InMemoryCategoryBudgetStore
import com.ftracker.mobile.feature.rules.domain.InMemoryMerchantRuleStore
import com.ftracker.mobile.feature.rules.domain.MerchantRuleRow
import com.ftracker.mobile.feature.rules.domain.MerchantRuleStore
import com.ftracker.mobile.feature.transactions.domain.AnnotationsSyncUpdate
import com.ftracker.mobile.feature.transactions.domain.CategoryEmoji
import com.ftracker.mobile.feature.transactions.domain.CategoryStore
import com.ftracker.mobile.feature.transactions.domain.InMemoryCategoryStore
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.CategorySyncUpdate
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.transactions.domain.ManualTransactionCreate
import com.ftracker.mobile.feature.transactions.domain.DeleteSyncUpdate
import com.ftracker.mobile.feature.transactions.domain.StatementImportRequest
import com.ftracker.mobile.feature.transactions.domain.StatementImportResult
import com.ftracker.mobile.feature.transactions.domain.StatementImportTxn
import com.ftracker.mobile.feature.transactions.domain.SyncMutationResult
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import com.ftracker.mobile.feature.transactions.domain.TransactionSyncCursor
import com.ftracker.mobile.feature.transactions.domain.TransactionSyncItem
import com.ftracker.mobile.feature.transactions.domain.TransactionSyncPage
import com.ftracker.mobile.feature.transactions.domain.CounterpartySyncPage
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import com.ftracker.mobile.feature.home.domain.PeriodSpend
import com.ftracker.mobile.feature.accounts.domain.HandPayment
import com.ftracker.mobile.feature.accounts.domain.AccountApproval
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.application.install
import io.ktor.server.http.content.singlePageApplication
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.util.UUID

fun Application.configureSyncApi(
    repository: TransactionInboxRepository,
    accountRepository: AccountRepository,
    syncPin: SyncPin,
    clock: Clock = Clock.systemUTC(),
    budgetStore: CategoryBudgetStore = InMemoryCategoryBudgetStore(),
    ruleStore: MerchantRuleStore = InMemoryMerchantRuleStore(),
    categoryStore: CategoryStore = InMemoryCategoryStore(),
    parity: SyncParityDependencies = SyncParityDependencies()
): Unit {
    val context: SyncContext = SyncContext(
        repository, accountRepository, syncPin, clock, budgetStore, ruleStore, categoryStore, parity
    )
    install(ContentNegotiation) {
        json(syncJson)
    }
    // ponytail: serialises versioned web writes so two tabs cannot both pass the check. A phone edit landing
    // between check and write is still possible; move the check into a Room transaction if that ever bites.
    val versionedWrites = Mutex()
    intercept(ApplicationCallPipeline.Plugins) {
        if (call.request.queryParameters[EXPECTED_VERSION_PARAM] == null) {
            proceed()
        } else {
            versionedWrites.withLock { proceed() }
        }
    }
    install(CORS) {
        allowMethod(HttpMethod.Options)
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Delete)
        allowHeader(HttpHeaders.Authorization)
        allowHeader(HttpHeaders.ContentType)
        allowCredentials = true
        exposeHeader(HttpHeaders.ContentDisposition)
        allowHost("localhost:5173", schemes = listOf("http"))
        allowHost("127.0.0.1:5173", schemes = listOf("http"))
    }
    install(StatusPages) {
        exception<IllegalArgumentException> { call, cause ->
            call.respond(
                HttpStatusCode.BadRequest,
                SyncErrorResponse(error = cause.message ?: "Invalid request")
            )
        }
    }
    routing {
        route("/api/v1") {
            get("/health") {
                call.respond(HttpStatusCode.OK, HealthResponse(status = "ok"))
            }
            syncInboxRoutes(context)
            syncAlertRoutes(context)
            syncPayeeRoutes(context)
            syncDataRoutes(context)
            route("/transactions") {
                install(createSyncPinPlugin(syncPin))
                syncSpendRoutes(context)
                get {
                    val afterUpdatedAtEpochMs: Long =
                        call.request.queryParameters["afterUpdatedAtEpochMs"]?.toLongOrNull() ?: 0L
                    val afterId: String = call.request.queryParameters["afterId"].orEmpty()
                    val limit: Int = call.request.queryParameters["limit"]?.toIntOrNull() ?: DEFAULT_LIMIT
                    require(limit in 1..MAX_LIMIT) { "limit must be between 1 and $MAX_LIMIT" }
                    require(afterUpdatedAtEpochMs >= 0L) { "afterUpdatedAtEpochMs must be >= 0" }
                    val page: TransactionSyncPage = repository.listTransactionsForSync(
                        cursor = TransactionSyncCursor(
                            updatedAtEpochMs = afterUpdatedAtEpochMs,
                            id = afterId
                        ),
                        limit = limit
                    )
                    call.respond(
                        HttpStatusCode.OK,
                        SyncTransactionsPageResponse(
                            items = page.items.map { item -> mapTransaction(item) },
                            nextCursor = page.nextCursor?.let { cursor ->
                                SyncCursorResponse(
                                    updatedAtEpochMs = cursor.updatedAtEpochMs,
                                    id = cursor.id
                                )
                            }
                        )
                    )
                }
                post {
                    val request: CreateTransactionRequest = call.receive()
                    require(request.amountMinor > 0L) { "amountMinor must be > 0" }
                    val type: TransactionType = runCatching {
                        TransactionType.valueOf(request.type.trim().uppercase())
                    }.getOrNull() ?: throw IllegalArgumentException("type must be DEBIT, CREDIT, or TRANSFER")
                    val channel: TransactionChannel = runCatching {
                        TransactionChannel.valueOf(request.channel.trim().uppercase())
                    }.getOrNull() ?: throw IllegalArgumentException("channel is invalid")
                    val digits: String? = request.instrumentLastDigits?.trim()?.ifBlank { null }
                    require(digits == null || digits.matches(Regex("^[0-9]{3,6}$"))) {
                        "instrumentLastDigits must be 3 to 6 digits"
                    }
                    request.accountId?.let { accountId -> requireValidUuid(accountId) }
                    val categoryId: String? = request.categoryId?.trim()?.ifBlank { null }
                    require(categoryId == null || categoryId.length <= MAX_CATEGORY_LENGTH) {
                        "categoryId must be at most $MAX_CATEGORY_LENGTH characters"
                    }
                    val note: String? = request.note?.trim()?.ifBlank { null }
                    require(note == null || note.length <= TransactionTags.MAX_NOTE_LENGTH) {
                        "note must be at most ${TransactionTags.MAX_NOTE_LENGTH} characters"
                    }
                    require(request.tags.size <= TransactionTags.MAX_TAGS) {
                        "tags must be at most ${TransactionTags.MAX_TAGS}"
                    }
                    request.occurredAtEpochMs?.let { occurredAt ->
                        require(occurredAt > 0L) { "occurredAtEpochMs must be > 0" }
                        validateIncomingTimestamp(occurredAt, clock)
                    }
                    val created: TransactionSyncItem = repository.createManual(
                        ManualTransactionCreate(
                            amountMinor = request.amountMinor,
                            merchantName = request.merchantName?.trim()?.ifBlank { null },
                            type = type,
                            channel = channel,
                            instrumentLastDigits = digits,
                            accountId = request.accountId,
                            categoryId = categoryId,
                            note = note,
                            tags = TransactionTags.normalize(request.tags),
                            occurredAtEpochMs = request.occurredAtEpochMs,
                            transferCounterpartyAccountId = request.transferCounterpartyAccountId
                                ?.also { targetId -> requireValidUuid(targetId) }
                        )
                    )
                    call.respond(HttpStatusCode.Created, mapTransaction(created))
                }
                put("/{id}/category") {
                    val transactionId: String = call.parameters["id"]
                        ?: throw IllegalArgumentException("Missing transaction id")
                    requireValidUuid(transactionId)
                    val request: CategoryUpdateRequest = call.receive()
                    val categoryId: String? = request.categoryId?.trim()?.ifBlank { null }
                    require(categoryId == null || categoryId.length <= MAX_CATEGORY_LENGTH) {
                        "categoryId must be at most $MAX_CATEGORY_LENGTH characters"
                    }
                    validateIncomingTimestamp(request.updatedAtEpochMs, clock)
                    if (!call.isExpectedTransaction(repository, transactionId)) return@put
                    call.respondMutation(
                        transactionId = transactionId,
                        result = repository.updateCategoryIfNewer(
                            CategorySyncUpdate(
                                transactionId = transactionId,
                                categoryId = categoryId,
                                updatedAtEpochMs = request.updatedAtEpochMs
                            )
                        )
                    )
                }
                put("/{id}/annotations") {
                    val transactionId: String = call.parameters["id"]
                        ?: throw IllegalArgumentException("Missing transaction id")
                    requireValidUuid(transactionId)
                    val request: AnnotationsUpdateRequest = call.receive()
                    val note: String? = request.note?.trim()?.ifBlank { null }
                    require(note == null || note.length <= TransactionTags.MAX_NOTE_LENGTH) {
                        "note must be at most ${TransactionTags.MAX_NOTE_LENGTH} characters"
                    }
                    require(request.tags.size <= TransactionTags.MAX_TAGS) {
                        "tags must be at most ${TransactionTags.MAX_TAGS}"
                    }
                    for (tag: String in request.tags) {
                        require(tag.trim().length in 1..TransactionTags.MAX_TAG_LENGTH) {
                            "each tag must be 1..${TransactionTags.MAX_TAG_LENGTH} characters"
                        }
                    }
                    validateIncomingTimestamp(request.updatedAtEpochMs, clock)
                    if (!call.isExpectedTransaction(repository, transactionId)) return@put
                    call.respondMutation(
                        transactionId = transactionId,
                        result = repository.updateAnnotationsIfNewer(
                            AnnotationsSyncUpdate(
                                transactionId = transactionId,
                                note = note,
                                tags = TransactionTags.normalize(request.tags),
                                updatedAtEpochMs = request.updatedAtEpochMs
                            )
                        )
                    )
                }
                delete("/{id}") {
                    val transactionId: String = call.parameters["id"]
                        ?: throw IllegalArgumentException("Missing transaction id")
                    requireValidUuid(transactionId)
                    val request: DeleteTransactionRequest = call.receive()
                    validateIncomingTimestamp(request.updatedAtEpochMs, clock)
                    if (!call.isExpectedTransaction(repository, transactionId)) return@delete
                    call.respondMutation(
                        transactionId = transactionId,
                        result = repository.softDeleteIfNewer(
                            DeleteSyncUpdate(
                                transactionId = transactionId,
                                updatedAtEpochMs = request.updatedAtEpochMs
                            )
                        )
                    )
                }
            }
            route("/counterparties") {
                install(createSyncPinPlugin(syncPin))
                get {
                    val afterUpdatedAtEpochMs: Long =
                        call.request.queryParameters["afterUpdatedAtEpochMs"]?.toLongOrNull() ?: 0L
                    val afterId: String = call.request.queryParameters["afterId"].orEmpty()
                    val limit: Int = call.request.queryParameters["limit"]?.toIntOrNull() ?: DEFAULT_LIMIT
                    require(limit in 1..MAX_LIMIT) { "limit must be between 1 and $MAX_LIMIT" }
                    val page: CounterpartySyncPage = repository.listCounterpartiesForSync(
                        cursor = TransactionSyncCursor(afterUpdatedAtEpochMs, afterId),
                        limit = limit
                    )
                    call.respond(
                        HttpStatusCode.OK,
                        SyncCounterpartiesPageResponse(
                            items = page.items.map { item ->
                                SyncCounterpartyResponse(
                                    id = item.id,
                                    kind = item.kind,
                                    displayName = item.displayName,
                                    defaultCategoryId = item.defaultCategoryId,
                                    identifiers = item.identifiers.map { identifier ->
                                        SyncCounterpartyIdentifierResponse(
                                            id = identifier.id,
                                            idType = identifier.idType,
                                            normalizedValue = identifier.normalizedValue,
                                            source = identifier.source,
                                            confidence = identifier.confidence,
                                            lastSeenAtEpochMs = identifier.lastSeenAtEpochMs
                                        )
                                    },
                                    updatedAtEpochMs = item.updatedAtEpochMs,
                                    deletedAtEpochMs = item.deletedAtEpochMs
                                )
                            },
                            nextCursor = page.nextCursor?.let { cursor ->
                                SyncCursorResponse(cursor.updatedAtEpochMs, cursor.id)
                            }
                        )
                    )
                }
            }
            route("/accounts") {
                install(createSyncPinPlugin(syncPin))
                syncAccountRoutes(context)
                get {
                    val afterUpdatedAtEpochMs: Long =
                        call.request.queryParameters["afterUpdatedAtEpochMs"]?.toLongOrNull() ?: 0L
                    val afterId: String = call.request.queryParameters["afterId"].orEmpty()
                    val limit: Int = call.request.queryParameters["limit"]?.toIntOrNull() ?: DEFAULT_LIMIT
                    require(limit in 1..MAX_LIMIT) { "limit must be between 1 and $MAX_LIMIT" }
                    val page: AccountSyncPage = accountRepository.listAccountsForSync(
                        cursor = TransactionSyncCursor(
                            updatedAtEpochMs = afterUpdatedAtEpochMs,
                            id = afterId
                        ),
                        limit = limit
                    )
                    val notOwnIds: Set<String> = accountRepository.listActiveAccounts()
                        .filterNot { account -> account.isOwnAccount }
                        .map { account -> account.id }
                        .toSet()
                    call.respond(
                        HttpStatusCode.OK,
                        SyncAccountsPageResponse(
                            items = page.items.map { item ->
                                SyncAccountResponse(
                                    id = item.id,
                                    displayName = item.displayName,
                                    kind = item.kind,
                                    bankCode = item.bankCode,
                                    lastDigits = item.lastDigits,
                                    currencyCode = item.currencyCode,
                                    creditLimitMinor = item.creditLimitMinor,
                                    rewardBaseBps = item.rewardBaseBps,
                                    rewardCategoryJson = item.rewardCategoryJson,
                                    colorHex = item.colorHex,
                                    isArchived = item.isArchived,
                                    isApproved = item.isApproved,
                                    updatedAtEpochMs = item.updatedAtEpochMs,
                                    deletedAtEpochMs = item.deletedAtEpochMs,
                                    statementDay = item.statementDay,
                                    pointValueMilliRupees = item.pointValueMilliRupees,
                                    utilizationTargetPercent = item.utilizationTargetPercent,
                                    isOwnAccount = item.id !in notOwnIds
                                )
                            },
                            nextCursor = page.nextCursor?.let { cursor ->
                                SyncCursorResponse(
                                    updatedAtEpochMs = cursor.updatedAtEpochMs,
                                    id = cursor.id
                                )
                            }
                        )
                    )
                }
                post("/{id}") {
                    val accountId: String = call.parameters["id"]
                        ?: throw IllegalArgumentException("Missing account id")
                    requireValidUuid(accountId)
                    val request: AccountCreateBody = call.receive()
                    require(request.displayName.isNotBlank()) { "displayName must not be blank" }
                    require(request.bankCode.isNotBlank()) { "bankCode must not be blank" }
                    require(request.lastDigits.matches(Regex("^[0-9]{3,6}$"))) {
                        "lastDigits must be 3-6 digits"
                    }
                    require(request.kind in setOf("CREDIT_CARD", "DEBIT_CARD", "BANK")) {
                        "kind must be CREDIT_CARD, DEBIT_CARD, or BANK"
                    }
                    require(request.statementDay == null || request.statementDay in AccountStatementDay.VALID) {
                        "statementDay must be 1-31 or null"
                    }
                    validateIncomingTimestamp(request.updatedAtEpochMs, clock)
                    call.respondMutation(
                        transactionId = accountId,
                        result = accountRepository.createAccount(
                            AccountCreateRequest(
                                id = accountId,
                                displayName = request.displayName.trim(),
                                kind = request.kind,
                                bankCode = request.bankCode.trim().uppercase(),
                                lastDigits = request.lastDigits.trim(),
                                currencyCode = request.currencyCode,
                                creditLimitMinor = request.creditLimitMinor,
                                rewardBaseBps = request.rewardBaseBps,
                                isApproved = request.isApproved,
                                statementDay = request.statementDay,
                                colorHex = request.colorHex
                            )
                        )
                    )
                }
                put("/{id}") {
                    val accountId: String = call.parameters["id"]
                        ?: throw IllegalArgumentException("Missing account id")
                    requireValidUuid(accountId)
                    val body: JsonObject = call.receive()
                    val request: AccountUpdateRequest = syncJson.decodeFromJsonElement(body)
                    require(request.displayName.isNotBlank()) { "displayName must not be blank" }
                    val statementDay: Int? = statementDayEdit(body)
                    validateIncomingTimestamp(request.updatedAtEpochMs, clock)
                    // The phone never approves a credit card without its limit.
                    if (request.isApproved) {
                        val current = accountRepository.listActiveAccounts().firstOrNull { it.id == accountId }
                        require(
                            current == null || current.isApproved ||
                                AccountApproval.canApprove(current.kind, request.creditLimitMinor)
                        ) { "a credit card needs a credit limit above 0" }
                    }
                    if (!call.isExpectedAccount(accountRepository, accountId)) return@put
                    call.respondMutation(
                        transactionId = accountId,
                        result = accountRepository.updateAccountIfNewer(
                            AccountMetadataUpdate(
                                accountId = accountId,
                                displayName = request.displayName.trim(),
                                creditLimitMinor = request.creditLimitMinor,
                                rewardBaseBps = request.rewardBaseBps,
                                rewardCategoryJson = request.rewardCategoryJson,
                                colorHex = request.colorHex,
                                isArchived = request.isArchived,
                                isApproved = request.isApproved,
                                updatedAtEpochMs = request.updatedAtEpochMs,
                                statementDay = statementDay
                            )
                        )
                    )
                }
                delete("/{id}") {
                    val accountId: String = call.parameters["id"]
                        ?: throw IllegalArgumentException("Missing account id")
                    requireValidUuid(accountId)
                    val request: DeleteAccountRequest = call.receive()
                    validateIncomingTimestamp(request.updatedAtEpochMs, clock)
                    if (!call.isExpectedAccount(accountRepository, accountId)) return@delete
                    call.respondMutation(
                        transactionId = accountId,
                        result = accountRepository.rejectAccountIfNewer(
                            accountId = accountId,
                            updatedAtEpochMs = request.updatedAtEpochMs
                        )
                    )
                }
            }
            route("/rewards") {
                install(createSyncPinPlugin(syncPin))
                post("/{id}/restore") {
                    val restored: Boolean = accountRepository.restoreRewardEntry(call.pathUuid())
                    call.respond(if (restored) HttpStatusCode.NoContent else HttpStatusCode.NotFound)
                }
                get {
                    val after: Long = call.request.queryParameters["afterUpdatedAtEpochMs"]?.toLongOrNull() ?: 0L
                    val rows = accountRepository.listRewardEntriesForSync(after)
                    call.respond(
                        HttpStatusCode.OK,
                        SyncRewardEntriesResponse(
                            rows.map { r ->
                                SyncRewardEntryResponse(
                                    r.id, r.accountId, r.kind, r.points, r.occurredAtEpochMs,
                                    r.note, r.updatedAtEpochMs, r.deletedAtEpochMs
                                )
                            }
                        )
                    )
                }
                post {
                    val body: RewardEntryBody = call.receive()
                    requireValidUuid(body.accountId)
                    val entry = accountRepository.addRewardEntry(
                        body.accountId, body.kind, body.points, body.occurredAtEpochMs, body.note
                    ) ?: return@post call.respond(HttpStatusCode.NotFound)
                    call.respond(
                        HttpStatusCode.Created,
                        SyncRewardEntryResponse(
                            entry.id, entry.accountId, entry.kind, entry.points, entry.occurredAtEpochMs,
                            entry.note, entry.updatedAtEpochMs, entry.deletedAtEpochMs
                        )
                    )
                }
                delete("/{id}") {
                    val id: String = call.parameters["id"] ?: throw IllegalArgumentException("Missing id")
                    requireValidUuid(id)
                    val removed: Boolean = accountRepository.deleteRewardEntry(id)
                    call.respond(if (removed) HttpStatusCode.NoContent else HttpStatusCode.NotFound)
                }
                get("/statements") {
                    val rows: List<StatementSummaryEntity> = accountRepository.listStatementSummaries()
                    call.respond(
                        HttpStatusCode.OK,
                        SyncStatementSummariesResponse(
                            rows.map { r: StatementSummaryEntity ->
                                SyncStatementSummaryResponse(
                                    id = r.id,
                                    accountId = r.accountId,
                                    sourceBankCode = r.sourceBankCode,
                                    periodStartEpochMs = r.periodStartEpochMs,
                                    periodEndEpochMs = r.periodEndEpochMs,
                                    cashbackMinor = r.cashbackMinor,
                                    pointsEarned = r.pointsEarned,
                                    pointsLabel = r.pointsLabel,
                                    interestMinor = r.interestMinor,
                                    feesMinor = r.feesMinor,
                                    gstMinor = r.gstMinor,
                                    rewardEntryId = r.rewardEntryId,
                                    updatedAtEpochMs = r.updatedAtEpochMs
                                )
                            }
                        )
                    )
                }
                put("/value/{accountId}") {
                    val accountId: String = call.parameters["accountId"] ?: throw IllegalArgumentException("Missing id")
                    requireValidUuid(accountId)
                    val body: PointValueBody = call.receive()
                    val ok: Boolean = accountRepository.setPointValue(accountId, body.pointValueMilliRupees)
                    call.respond(if (ok) HttpStatusCode.NoContent else HttpStatusCode.NotFound)
                }
            }
            route("/budgets") {
                install(createSyncPinPlugin(syncPin))
                get {
                    val items: List<CategoryBudgetRow> = budgetStore.listBudgets()
                    val period = PeriodSpend.forCurrentMonth(
                        transactions = accountRepository.observeActiveTransactions().first(),
                        accounts = accountRepository.observeAccounts().first(),
                        statements = accountRepository.observeStatements().first(),
                        budgetTotalMinor = items.sumOf { row -> row.amountMinor },
                        nowEpochMs = clock.millis()
                    )
                    call.respond(
                        HttpStatusCode.OK,
                        SyncBudgetsResponse(
                            items = items.map { row ->
                                SyncCategoryBudgetResponse(
                                    categoryId = row.categoryId,
                                    amountMinor = row.amountMinor,
                                    updatedAtEpochMs = row.updatedAtEpochMs
                                )
                            },
                            monthSpendMinor = period.spendMinor,
                            remainingMinor = period.remainingMinor
                        )
                    )
                }
                put {
                    val body: SyncBudgetsReplaceBody = call.receive()
                    require(body.budgets.size <= MAX_BUDGETS) {
                        "budgets must be at most $MAX_BUDGETS"
                    }
                    val nowEpochMs: Long = clock.millis()
                    val seen: MutableSet<String> = mutableSetOf()
                    val rows: List<CategoryBudgetRow> = body.budgets.map { item ->
                        val categoryId: String = item.categoryId.trim()
                        require(categoryId.isNotEmpty() && categoryId.length <= MAX_CATEGORY_LENGTH) {
                            "categoryId must be 1..$MAX_CATEGORY_LENGTH characters"
                        }
                        require(seen.add(categoryId)) { "duplicate categoryId: $categoryId" }
                        require(item.amountMinor > 0L) { "amountMinor must be > 0" }
                        CategoryBudgetRow(
                            categoryId = categoryId,
                            amountMinor = item.amountMinor,
                            updatedAtEpochMs = nowEpochMs
                        )
                    }
                    budgetStore.replaceBudgets(rows)
                    call.respond(
                        HttpStatusCode.OK,
                        SyncBudgetsResponse(
                            items = rows.map { row ->
                                SyncCategoryBudgetResponse(
                                    categoryId = row.categoryId,
                                    amountMinor = row.amountMinor,
                                    updatedAtEpochMs = row.updatedAtEpochMs
                                )
                            }
                        )
                    )
                }
            }
            route("/rules") {
                install(createSyncPinPlugin(syncPin))
                get {
                    val items: List<MerchantRuleRow> = ruleStore.listRules()
                    call.respond(
                        HttpStatusCode.OK,
                        SyncRulesResponse(
                            items = items.map { row ->
                                SyncMerchantRuleResponse(
                                    id = row.id,
                                    merchantContains = row.merchantContains,
                                    categoryId = row.categoryId,
                                    updatedAtEpochMs = row.updatedAtEpochMs
                                )
                            }
                        )
                    )
                }
                put {
                    val body: SyncRulesReplaceBody = call.receive()
                    require(body.rules.size <= MAX_RULES) {
                        "rules must be at most $MAX_RULES"
                    }
                    val nowEpochMs: Long = clock.millis()
                    val seenIds: MutableSet<String> = mutableSetOf()
                    // The payee link is phone-only data; a replace-all from the web must not drop it.
                    val payeeByRuleId: Map<String, String?> = ruleStore.listRules()
                        .associate { row -> row.id to row.counterpartyId }
                    val rows: List<MerchantRuleRow> = body.rules.map { item ->
                        // Payee rules the phone creates have ids like "counterparty-<uuid>".
                        requireValidUuid(item.id.removePrefix("counterparty-"))
                        require(seenIds.add(item.id)) { "duplicate rule id: ${item.id}" }
                        val merchantContains: String = item.merchantContains.trim()
                        require(
                            merchantContains.isNotEmpty() &&
                                merchantContains.length <= MAX_MERCHANT_CONTAINS_LENGTH
                        ) {
                            "merchantContains must be 1..$MAX_MERCHANT_CONTAINS_LENGTH characters"
                        }
                        val categoryId: String = item.categoryId.trim()
                        require(categoryId.isNotEmpty() && categoryId.length <= MAX_CATEGORY_LENGTH) {
                            "categoryId must be 1..$MAX_CATEGORY_LENGTH characters"
                        }
                        MerchantRuleRow(
                            id = item.id,
                            merchantContains = merchantContains,
                            categoryId = categoryId,
                            updatedAtEpochMs = nowEpochMs,
                            counterpartyId = payeeByRuleId[item.id]
                        )
                    }
                    ruleStore.replaceRules(rows)
                    call.respond(
                        HttpStatusCode.OK,
                        SyncRulesResponse(
                            items = rows.map { row ->
                                SyncMerchantRuleResponse(
                                    id = row.id,
                                    merchantContains = row.merchantContains,
                                    categoryId = row.categoryId,
                                    updatedAtEpochMs = row.updatedAtEpochMs
                                )
                            }
                        )
                    )
                }
            }
            route("/categories") {
                install(createSyncPinPlugin(syncPin))
                get {
                    val items: List<LedgerCategory> = categoryStore.listCategories()
                    call.respond(
                        HttpStatusCode.OK,
                        SyncCategoriesResponse(items = items.map { row -> row.toSyncResponse() })
                    )
                }
                put {
                    val body: SyncCategoriesReplaceBody = call.receive()
                    require(body.categories.size <= MAX_LEDGER_CATEGORIES) {
                        "categories must be at most $MAX_LEDGER_CATEGORIES"
                    }
                    val nowEpochMs: Long = clock.millis()
                    val seenIds: MutableSet<String> = mutableSetOf()
                    val storedEmoji: Map<String, String?> = categoryStore.listCategories()
                        .associate { row -> row.id to row.emoji }
                    val rows: List<LedgerCategory> = body.categories.map { item ->
                        val id: String = item.id.trim()
                        require(id.isNotEmpty() && id.length <= MAX_CATEGORY_LENGTH) {
                            "id must be 1..$MAX_CATEGORY_LENGTH characters"
                        }
                        require(seenIds.add(id)) { "duplicate category id: $id" }
                        val label: String = item.label.trim()
                        require(label.isNotEmpty() && label.length <= MAX_CATEGORY_LABEL_LENGTH) {
                            "label must be 1..$MAX_CATEGORY_LABEL_LENGTH characters"
                        }
                        val emoji: String? = if (item.emoji == null) {
                            storedEmoji[id].takeUnless { item.isBuiltIn }
                        } else {
                            CategoryEmoji.normalize(item.emoji, item.isBuiltIn)
                        }
                        LedgerCategory(
                            id = id,
                            label = label,
                            position = item.position,
                            isBuiltIn = item.isBuiltIn,
                            updatedAtEpochMs = nowEpochMs,
                            emoji = emoji
                        )
                    }
                    categoryStore.replaceAll(rows)
                    call.respond(
                        HttpStatusCode.OK,
                        SyncCategoriesResponse(items = rows.map { row -> row.toSyncResponse() })
                    )
                }
            }
            route("/imports") {
                install(createSyncPinPlugin(syncPin))
                syncLedgerImportRoute(context)
                post("/statements") {
                    val body: StatementImportBody = call.receive()
                    val allowedImportBanks: Set<String> = setOf("SBI", "HDFC", "SLICE")
                    require(body.sourceBankCode.trim().uppercase() in allowedImportBanks) {
                        "sourceBankCode must be one of ${allowedImportBanks.joinToString()}"
                    }
                    requireValidUuid(body.accountId)
                    require(body.transactions.isNotEmpty()) { "transactions must not be empty" }
                    if (body.rewards != null) {
                        require(body.statementFromEpochMs != null && body.statementToEpochMs != null) {
                            "rewards need statementFromEpochMs and statementToEpochMs"
                        }
                        require(body.statementFromEpochMs <= body.statementToEpochMs) {
                            "statementFromEpochMs must not be after statementToEpochMs"
                        }
                    }
                    require(body.transactions.size <= MAX_IMPORT_TXNS) {
                        "transactions must be at most $MAX_IMPORT_TXNS"
                    }
                    val allowedChannels: Set<String> = setOf(
                        "UPI", "IMPS", "NEFT", "RTGS", "ATM", "POS", "CARD", "ONLINE", "WALLET", "UNKNOWN", "OTHER"
                    )
                    val allowedTypes: Set<String> = setOf("DEBIT", "CREDIT")
                    for (txn: StatementImportTxnBody in body.transactions) {
                        require(txn.type in allowedTypes) { "type must be DEBIT or CREDIT" }
                        require(txn.amountMinor > 0L) { "amountMinor must be > 0" }
                        require(txn.occurredAtEpochMs > 0L) { "occurredAtEpochMs must be > 0" }
                        require(txn.channel.uppercase() in allowedChannels) { "channel is invalid" }
                        require(txn.currencyCode == "INR") { "currencyCode must be INR" }
                        require(txn.descriptionRaw.length <= MAX_DESCRIPTION_LENGTH) {
                            "descriptionRaw must be at most $MAX_DESCRIPTION_LENGTH characters"
                        }
                    }
                    val result: StatementImportResult = repository.importStatementTransactions(
                        StatementImportRequest(
                            sourceBankCode = body.sourceBankCode.trim().uppercase(),
                            accountId = body.accountId,
                            statementFromEpochMs = body.statementFromEpochMs,
                            statementToEpochMs = body.statementToEpochMs,
                            transactions = body.transactions.map { txn ->
                                StatementImportTxn(
                                    occurredAtEpochMs = txn.occurredAtEpochMs,
                                    type = txn.type,
                                    amountMinor = txn.amountMinor,
                                    currencyCode = txn.currencyCode,
                                    channel = txn.channel.uppercase().let { channel ->
                                        if (channel == "OTHER") "UNKNOWN" else channel
                                    },
                                    instrumentType = txn.instrumentType.ifBlank { "ACCOUNT" },
                                    instrumentLastDigits = txn.instrumentLastDigits,
                                    merchantName = txn.merchantName?.trim()?.ifBlank { null },
                                    reference = txn.reference?.trim()?.ifBlank { null },
                                    availableBalanceMinor = txn.availableBalanceMinor,
                                    descriptionRaw = txn.descriptionRaw
                                )
                            },
                            rewards = body.rewards?.let { r: StatementRewardsBody ->
                                StatementRewards(
                                    cashbackMinor = r.cashbackMinor,
                                    pointsEarned = r.pointsEarned,
                                    pointsLabel = r.pointsLabel,
                                    interestMinor = r.interestMinor,
                                    feesMinor = r.feesMinor,
                                    gstMinor = r.gstMinor
                                )
                            }
                        )
                    )
                    call.respond(
                        HttpStatusCode.OK,
                        StatementImportResponse(
                            inserted = result.inserted,
                            matched = result.matched,
                            skippedDuplicate = result.skippedDuplicate,
                            duplicateIds = result.duplicateIds,
                            matchedIds = result.matchedIds,
                            missed = result.missed.map { miss ->
                                StatementImportMissBody(
                                    descriptionRaw = miss.descriptionRaw,
                                    amountMinor = miss.amountMinor,
                                    type = miss.type,
                                    occurredAtEpochMs = miss.occurredAtEpochMs
                                )
                            }
                        )
                    )
                }
            }
            route("/statements") {
                install(createSyncPinPlugin(syncPin))
                syncBillRoutes(context)
                get {
                    val afterUpdatedAtEpochMs: Long =
                        call.request.queryParameters["afterUpdatedAtEpochMs"]?.toLongOrNull() ?: 0L
                    val afterId: String = call.request.queryParameters["afterId"].orEmpty()
                    val limit: Int = call.request.queryParameters["limit"]?.toIntOrNull() ?: DEFAULT_LIMIT
                    require(limit in 1..MAX_LIMIT) { "limit must be between 1 and $MAX_LIMIT" }
                    val page: StatementSyncPage = accountRepository.listStatementsForSync(
                        cursor = TransactionSyncCursor(
                            updatedAtEpochMs = afterUpdatedAtEpochMs,
                            id = afterId
                        ),
                        limit = limit
                    )
                    val linkedSums: Map<String, Long> = accountRepository.observeLinkedStatementSums().first()
                    val handPayments: Map<String, List<HandPayment>> =
                        accountRepository.observeHandPayments().first().groupBy { hand -> hand.statementId }
                    call.respond(
                        HttpStatusCode.OK,
                        SyncStatementsPageResponse(
                            items = page.items.map { item ->
                                SyncStatementResponse(
                                    id = item.id,
                                    accountId = item.accountId,
                                    totalDueMinor = item.totalDueMinor,
                                    minimumDueMinor = item.minimumDueMinor,
                                    dueDateEpochMs = item.dueDateEpochMs,
                                    statementDateEpochMs = item.statementDateEpochMs,
                                    paidMinor = item.paidMinor,
                                    status = item.status,
                                    isOverdue = DueTimeline.isOverdue(
                                        status = item.status,
                                        dueDateEpochMs = item.dueDateEpochMs,
                                        nowEpochMs = clock.millis()
                                    ),
                                    updatedAtEpochMs = item.updatedAtEpochMs,
                                    deletedAtEpochMs = item.deletedAtEpochMs,
                                    linkedMinor = linkedSums[item.id] ?: 0L,
                                    handPayments = handPayments[item.id].orEmpty().map { hand ->
                                        SyncHandPaymentResponse(
                                            hand.id, hand.amountMinor, hand.recordedAtEpochMs, hand.matchedMinor
                                        )
                                    }
                                )
                            },
                            nextCursor = page.nextCursor?.let { cursor ->
                                SyncCursorResponse(
                                    updatedAtEpochMs = cursor.updatedAtEpochMs,
                                    id = cursor.id
                                )
                            }
                        )
                    )
                }
                put("/{id}/payment") {
                    val statementId: String = call.parameters["id"]
                        ?: throw IllegalArgumentException("Missing statement id")
                    requireValidUuid(statementId)
                    val request: StatementPaymentRequest = call.receive()
                    require(request.paidMinor >= 0L) { "paidMinor must be >= 0" }
                    require(request.status in setOf("OPEN", "PARTIAL", "OVERDUE", "PAID")) {
                        "status must be OPEN, PARTIAL, OVERDUE, or PAID"
                    }
                    validateIncomingTimestamp(request.updatedAtEpochMs, clock)
                    if (call.request.queryParameters[EXPECTED_VERSION_PARAM] != null) {
                        val current: Long? = accountRepository.observeStatements().first()
                            .firstOrNull { it.id == statementId }?.updatedAtEpochMs
                        if (!call.isExpectedVersion(statementId, current)) return@put
                    }
                    call.respondMutation(
                        transactionId = statementId,
                        result = accountRepository.updateStatementPaymentIfNewer(
                            StatementPaymentUpdate(
                                statementId = statementId,
                                paidMinor = request.paidMinor,
                                status = request.status,
                                updatedAtEpochMs = request.updatedAtEpochMs
                            )
                        )
                    )
                }
            }
        }
        if (hasDashboardIndex()) {
            singlePageApplication {
                useResources = true
                filesPath = "dashboard"
                defaultPage = "index.html"
            }
        }
    }
}

private val syncJson: Json = Json {
    explicitNulls = true
    ignoreUnknownKeys = false
    encodeDefaults = true
}

/** Absent key = keep the stored day; JSON null = clear; integer 1–31 = set; anything else = 400. */
private fun statementDayEdit(body: JsonObject): Int? {
    val value: JsonElement = body["statementDay"] ?: return AccountStatementDay.UNCHANGED
    if (value is JsonNull) {
        return null
    }
    val day: Int? = (value as? JsonPrimitive)?.takeUnless { primitive -> primitive.isString }?.intOrNull
    require(day != null && day in AccountStatementDay.VALID) { "statementDay must be 1-31 or null" }
    return day
}

private fun hasDashboardIndex(): Boolean {
    return HealthResponse::class.java.classLoader?.getResource("dashboard/index.html") != null
}

internal fun validCategoryId(raw: String?): String? {
    val categoryId: String? = raw?.trim()?.ifBlank { null }
    require(categoryId == null || categoryId.length <= MAX_CATEGORY_LENGTH) {
        "categoryId must be at most $MAX_CATEGORY_LENGTH characters"
    }
    return categoryId
}

internal fun createSyncPinPlugin(syncPin: SyncPin) = createRouteScopedPlugin(name = "SyncPinAuth") {
    onCall { call ->
        val authorization: String? = call.request.headers[HttpHeaders.Authorization]
        val token: String? = authorization
            ?.takeIf { header -> header.startsWith(BEARER_PREFIX, ignoreCase = true) }
            ?.substring(BEARER_PREFIX.length)
            ?.trim()
        if (token.isNullOrEmpty()) {
            call.respond(HttpStatusCode.Unauthorized, SyncErrorResponse(error = "Unauthorized"))
            return@onCall
        }
        when (syncPin.verify(token)) {
            PinVerificationResult.Accepted -> Unit
            PinVerificationResult.Rejected -> {
                call.respond(HttpStatusCode.Unauthorized, SyncErrorResponse(error = "Unauthorized"))
            }
            PinVerificationResult.Locked -> {
                call.respond(HttpStatusCode.TooManyRequests, SyncErrorResponse(error = "PIN locked"))
            }
        }
    }
}

private suspend fun ApplicationCall.isExpectedTransaction(
    repository: TransactionInboxRepository,
    id: String
): Boolean {
    if (request.queryParameters[EXPECTED_VERSION_PARAM] == null) return true
    return isExpectedVersion(id, repository.findTransaction(id)?.updatedAtEpochMs)
}

private suspend fun ApplicationCall.isExpectedAccount(accounts: AccountRepository, id: String): Boolean {
    if (request.queryParameters[EXPECTED_VERSION_PARAM] == null) return true
    return isExpectedVersion(id, accounts.listActiveAccounts().firstOrNull { it.id == id }?.updatedAtEpochMs)
}

private suspend fun ApplicationCall.respondMutation(
    transactionId: String,
    result: SyncMutationResult
): Unit {
    when (result) {
        is SyncMutationResult.Applied -> respond(
            HttpStatusCode.OK,
            SyncMutationResponse(id = transactionId, updatedAtEpochMs = result.updatedAtEpochMs)
        )
        is SyncMutationResult.Conflict -> respond(
            HttpStatusCode.Conflict,
            SyncConflictResponse(
                id = transactionId,
                currentUpdatedAtEpochMs = result.currentUpdatedAtEpochMs
            )
        )
        SyncMutationResult.NotFound -> respond(
            HttpStatusCode.NotFound,
            SyncErrorResponse(error = "Not found")
        )
        SyncMutationResult.NotReviewable -> respond(
            HttpStatusCode.UnprocessableEntity,
            SyncErrorResponse(error = "Not reviewable")
        )
    }
}

private fun mapTransaction(item: TransactionSyncItem): SyncTransactionResponse {
    return SyncTransactionResponse(
        id = item.id,
        sourceBankCode = item.sourceBankCode,
        type = item.type,
        amountMinor = item.amountMinor,
        currencyCode = item.currencyCode,
        channel = item.channel,
        instrumentType = item.instrumentType,
        instrumentLastDigits = item.instrumentLastDigits,
        merchantName = item.merchantName,
        reference = item.reference,
        availableBalanceMinor = item.availableBalanceMinor,
        occurredAtEpochMs = item.occurredAtEpochMs,
        createdAtEpochMs = item.createdAtEpochMs,
        updatedAtEpochMs = item.updatedAtEpochMs,
        deletedAtEpochMs = item.deletedAtEpochMs,
        categoryId = item.categoryId,
        accountId = item.accountId,
        transferCounterpartyAccountId = item.transferCounterpartyAccountId,
        isPossibleDuplicate = item.isPossibleDuplicate,
        descriptionRaw = item.descriptionRaw,
        note = item.note,
        tags = item.tags,
        counterpartyId = item.counterpartyId
    )
}

private fun LedgerCategory.toSyncResponse(): SyncLedgerCategoryResponse {
    return SyncLedgerCategoryResponse(
        id = id,
        label = label,
        position = position,
        isBuiltIn = isBuiltIn,
        updatedAtEpochMs = updatedAtEpochMs,
        emoji = emoji
    )
}

internal fun requireValidUuid(value: String): Unit {
    runCatching { UUID.fromString(value) }.getOrElse {
        throw IllegalArgumentException("id must be a UUID")
    }
}

internal fun validateIncomingTimestamp(updatedAtEpochMs: Long, clock: Clock): Unit {
    require(updatedAtEpochMs > 0L) { "updatedAtEpochMs must be > 0" }
    val maxAllowed: Long = clock.millis() + MAX_FUTURE_SKEW_MS
    require(updatedAtEpochMs <= maxAllowed) { "updatedAtEpochMs is too far in the future" }
}

private const val BEARER_PREFIX: String = "Bearer "
private const val DEFAULT_LIMIT: Int = 100
private const val MAX_LIMIT: Int = 500
private const val MAX_CATEGORY_LENGTH: Int = 128
private const val MAX_IMPORT_TXNS: Int = 5000
private const val MAX_DESCRIPTION_LENGTH: Int = 4000
private const val MAX_BUDGETS: Int = 64
private const val MAX_RULES: Int = 200
private const val MAX_LEDGER_CATEGORIES: Int = 64
private const val MAX_CATEGORY_LABEL_LENGTH: Int = 64
private const val MAX_MERCHANT_CONTAINS_LENGTH: Int = 128
private const val MAX_FUTURE_SKEW_MS: Long = 5L * 60L * 1000L
