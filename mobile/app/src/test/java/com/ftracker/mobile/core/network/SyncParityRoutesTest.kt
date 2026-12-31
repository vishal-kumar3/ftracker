package com.ftracker.mobile.core.network

import com.ftracker.mobile.core.transactions.TeachSpan
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import com.ftracker.mobile.feature.accounts.domain.CardMergeResult
import com.ftracker.mobile.feature.accounts.domain.StatementPaymentUpdate
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyRepository
import com.ftracker.mobile.feature.rules.domain.InMemoryMerchantRuleStore
import com.ftracker.mobile.feature.rules.domain.MerchantRuleRow
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.CsvExportOptions
import com.ftracker.mobile.feature.transactions.domain.CsvImportResult
import com.ftracker.mobile.feature.transactions.domain.ExportPrivacy
import com.ftracker.mobile.feature.transactions.domain.SyncMutationResult
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import com.ftracker.mobile.feature.transactions.domain.UnmatchedTeachAlert
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.flow.flowOf
import java.io.Reader
import java.io.Writer
import java.lang.reflect.Proxy
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SyncParityRoutesTest {
    private val clock: Clock = Clock.fixed(Instant.parse("2026-07-13T12:00:00Z"), ZoneOffset.UTC)
    private val now: Long = clock.millis()
    private val id: String = "11111111-1111-1111-1111-111111111111"
    private val otherId: String = "22222222-2222-2222-2222-222222222222"
    private val pin: SyncPin = SyncPin(clock = clock)
    private val pinValue: String = pin.rotate()

    /** Only the methods a test names exist; anything else fails the request. */
    private inline fun <reified T> stub(vararg handlers: Pair<String, (List<Any?>) -> Any?>): T {
        val byName: Map<String, (List<Any?>) -> Any?> = handlers.toMap()
        return Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            val handler: (List<Any?>) -> Any? = byName[method.name] ?: error("unexpected ${method.name}")
            handler(args?.toList().orEmpty())
        } as T
    }

    private fun serve(
        repository: TransactionInboxRepository = stub(),
        accounts: AccountRepository = stub(),
        rules: InMemoryMerchantRuleStore = InMemoryMerchantRuleStore(),
        parity: SyncParityDependencies = SyncParityDependencies(),
        block: suspend ApplicationTestBuilder.() -> Unit
    ): Unit = testApplication {
        application {
            configureSyncApi(
                repository = repository,
                accountRepository = accounts,
                syncPin = pin,
                clock = clock,
                ruleStore = rules,
                parity = parity
            )
        }
        block()
    }

    private fun HttpRequestBuilder.authorized(body: String? = null): Unit {
        header(HttpHeaders.Authorization, "Bearer $pinValue")
        if (body != null) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }
    }

    private suspend fun ApplicationTestBuilder.send(path: String, body: String): HttpResponse =
        client.post(path) { authorized(body) }

    private fun row(
        isReviewed: Boolean = false,
        deletedAt: Long? = null,
        updatedAt: Long = 100L
    ): TransactionEntity = TransactionEntity(
        id = id, sourceAlertId = otherId, sourceBankCode = "AXIS", type = "DEBIT", amountMinor = 5_000L,
        currencyCode = "INR", channel = "CARD", instrumentType = "CREDIT_CARD", instrumentLastDigits = "1234",
        merchantName = "Kirana", reference = null, availableBalanceMinor = null, confidence = 0.5,
        occurredAtEpochMs = now - 1_000L, createdAtEpochMs = 1L, updatedAtEpochMs = updatedAt,
        deletedAtEpochMs = deletedAt, isReviewed = isReviewed, possibleDuplicateOfId = null, categoryId = null,
        accountId = otherId, transferCounterpartyAccountId = null
    )

    private fun account(updatedAt: Long = 100L): AccountEntity = AccountEntity(
        id = otherId, displayName = "AXIS ••••1234", kind = "CREDIT_CARD", bankCode = "AXIS", lastDigits = "1234",
        currencyCode = "INR", creditLimitMinor = 100_000L, rewardBaseBps = null, rewardCategoryJson = null,
        colorHex = null, isArchived = false, isApproved = true, createdAtEpochMs = 1L, updatedAtEpochMs = updatedAt,
        deletedAtEpochMs = null
    )

    @Test
    fun inboxListCarriesWhatThePhoneCardShows(): Unit {
        val item: TransactionInboxItem = TransactionInboxItem(
            alertId = otherId, transactionId = id, sourcePackage = "bank.app", title = "AXISBK",
            text = "Spent Rs 50 on card XX1234", postedAtEpochMs = 1L, sourceBankCode = "AXIS",
            type = TransactionType.DEBIT, amountMinor = 5_000L, currencyCode = "INR", channel = null,
            instrumentType = "CARD", instrumentLastDigits = "1234", merchantName = "Kirana", reference = null,
            confidence = 0.5, isReviewed = false, isPossibleDuplicate = false, hasParsedTransaction = true
        )
        val rules: InMemoryMerchantRuleStore = InMemoryMerchantRuleStore()
        kotlinx.coroutines.runBlocking {
            rules.replaceRules(listOf(MerchantRuleRow("r", "kirana", "groceries", 1L)))
        }
        serve(
            repository = stub(
                "observeInbox" to { _ -> flowOf(listOf(item)) },
                "creditCardNeedingLimit" to { _ -> otherId }
            ),
            accounts = stub("observeActiveTransactions" to { _ -> flowOf(listOf(row())) }),
            rules = rules
        ) {
            assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/inbox").status)
            val body: String = client.get("/api/v1/inbox") { authorized() }.bodyAsText()
            assertContains(body, "Spent Rs 50 on card XX1234")
            assertContains(body, "\"suggestedCategoryId\":\"groceries\"")
            assertContains(body, "\"confidenceBand\":\"LOW\"")
            assertContains(body, "\"creditLimitAccountId\":\"$otherId\"")
            assertContains(body, "\"needsAccountChoice\":true")
            assertContains(body, "\"updatedAtEpochMs\":100")
        }
    }

    @Test
    fun aWriteBuiltFromAnOlderVersionIsRejectedEvenWithANewerStamp(): Unit {
        val calls: MutableList<String> = mutableListOf()
        serve(
            repository = stub(
                "findTransaction" to { _ -> row(updatedAt = 200L) },
                "updateCategoryIfNewer" to { _ -> calls.add("category"); SyncMutationResult.Applied(now) },
                "softDeleteIfNewer" to { _ -> calls.add("delete"); SyncMutationResult.Applied(now) }
            ),
            accounts = stub("listActiveAccounts" to { _ -> listOf(account(updatedAt = 200L)) })
        ) {
            val stale: String = "?expectedUpdatedAtEpochMs=100"
            val body: String = """{"categoryId":"groceries","updatedAtEpochMs":$now}"""
            val category: HttpResponse = client.put("/api/v1/transactions/$id/category$stale") { authorized(body) }
            assertEquals(HttpStatusCode.Conflict, category.status)
            assertContains(category.bodyAsText(), "\"currentUpdatedAtEpochMs\":200")
            val delete: HttpResponse = client.delete("/api/v1/transactions/$id$stale") {
                authorized("""{"updatedAtEpochMs":$now}""")
            }
            assertEquals(HttpStatusCode.Conflict, delete.status)
            // Routes gated by isNewerWrite share the check.
            assertEquals(
                HttpStatusCode.Conflict,
                send("/api/v1/inbox/$id/discard$stale", """{"updatedAtEpochMs":$now}""").status
            )
            assertEquals(
                HttpStatusCode.Conflict,
                client.put("/api/v1/accounts/$otherId/own-account$stale") {
                    authorized("""{"isOwn":false,"updatedAtEpochMs":$now}""")
                }.status
            )
            assertEquals(emptyList<String>(), calls)
            val current: String = "/api/v1/transactions/$id/category?expectedUpdatedAtEpochMs=200"
            assertEquals(HttpStatusCode.OK, client.put(current) { authorized(body) }.status)
            // Old clients send no expected version and keep working.
            assertEquals(HttpStatusCode.OK, client.put("/api/v1/transactions/$id/category") { authorized(body) }.status)
            assertEquals(listOf("category", "category"), calls)
        }
    }

    @Test
    fun approveAsksForTheCardLimitAndRejectsStaleWrites(): Unit {
        val calls: MutableList<String> = mutableListOf()
        serve(
            repository = stub(
                "findTransaction" to { _ -> row() },
                "observeInbox" to { _ -> flowOf(listOf(inboxItem())) },
                "creditCardNeedingLimit" to { _ -> otherId },
                "setCreditLimit" to { args -> calls.add("limit ${args[1]}"); true },
                "approve" to { _ -> calls.add("approve"); true }
            )
        ) {
            val path: String = "/api/v1/inbox/$id/approve"
            assertEquals(HttpStatusCode.Conflict, send(path, """{"updatedAtEpochMs":100}""").status)
            val asked: HttpResponse = send(path, """{"updatedAtEpochMs":101}""")
            assertEquals(HttpStatusCode.UnprocessableEntity, asked.status)
            assertContains(asked.bodyAsText(), "credit_limit_required")
            assertEquals(emptyList<String>(), calls)
            assertEquals(
                HttpStatusCode.OK,
                send(path, """{"updatedAtEpochMs":101,"creditLimitMinor":900000}""").status
            )
            assertEquals(listOf("limit 900000", "approve"), calls)
        }
    }

    private fun inboxItem(
        counterpartyAccountId: String? = null,
        categoryId: String? = null
    ): TransactionInboxItem = TransactionInboxItem(
        alertId = otherId, transactionId = id, sourcePackage = "bank.app", title = "AXISBK",
        text = "Rs 50 debited", postedAtEpochMs = 1L, sourceBankCode = "AXIS", type = TransactionType.DEBIT,
        amountMinor = 5_000L, currencyCode = "INR", channel = null, instrumentLastDigits = "1234",
        merchantName = "Kirana", reference = null, confidence = 0.9, isReviewed = false,
        isPossibleDuplicate = false, hasParsedTransaction = true, categoryId = categoryId,
        accountId = otherId, transferCounterpartyAccountId = counterpartyAccountId
    )

    @Test
    fun approvingAProposedTransferSavesItAsOneLikeThePhone(): Unit {
        var limitNeeded: Boolean = false
        val saved: MutableList<TransactionCandidateUpdate> = mutableListOf()
        serve(
            repository = stub(
                "findTransaction" to { _ -> row() },
                "observeInbox" to { _ -> flowOf(listOf(inboxItem(counterpartyAccountId = id))) },
                "creditCardNeedingLimit" to { _ -> otherId.takeIf { limitNeeded } },
                "setCreditLimit" to { _ -> true },
                "editAndApprove" to { args -> saved.add(args[0] as TransactionCandidateUpdate) }
            )
        ) {
            val path: String = "/api/v1/inbox/$id/approve"
            assertEquals(HttpStatusCode.OK, send(path, """{"updatedAtEpochMs":101}""").status)
            limitNeeded = true
            assertEquals(
                HttpStatusCode.OK,
                send(path, """{"updatedAtEpochMs":101,"creditLimitMinor":900000}""").status
            )
            assertEquals(
                List(2) { TransactionType.TRANSFER to listOf("own_transfer") },
                saved.map { it.type to it.tags }
            )
            assertEquals(id, saved.first().transferCounterpartyAccountId)
        }
    }

    @Test
    fun approveFilesUnderTheSuggestedCategoryWhenNoneIsSent(): Unit {
        var filedAs: Any? = null
        serve(
            repository = stub(
                "findTransaction" to { _ -> row() },
                "observeInbox" to { _ -> flowOf(listOf(inboxItem(categoryId = "groceries"))) },
                "creditCardNeedingLimit" to { _ -> null },
                "approve" to { args -> filedAs = args[1]; true }
            )
        ) {
            send("/api/v1/inbox/$id/approve", """{"updatedAtEpochMs":101}""")
            assertEquals("groceries", filedAs)
        }
    }

    @Test
    fun mergeUndoFindsTheDeletedPayee(): Unit {
        var deletedAt: Long? = 100L
        var undone: Boolean = false
        val payees: CounterpartyRepository = stub(
            // As in Room: find() hides deleted rows.
            "find" to { _ -> null },
            "findAnyState" to { _ ->
                CounterpartyEntity(
                    id = id, kind = "MERCHANT", displayName = "Kirana", defaultCategoryId = null,
                    ownAccountId = null, createdAtEpochMs = 1L, updatedAtEpochMs = 100L, deletedAtEpochMs = deletedAt
                )
            },
            "undoMerge" to { _ -> undone = true; true }
        )
        serve(parity = SyncParityDependencies(counterparties = payees)) {
            val body: String = """{"fromId":"$id","intoId":"$otherId","identifierIds":[],""" +
                """"transactionIds":[],"didOptOutTarget":false}"""
            assertEquals(HttpStatusCode.NoContent, send("/api/v1/payees/merge/undo", body).status)
            assertEquals(true, undone)
            deletedAt = null
            assertContains(send("/api/v1/payees/merge/undo", body).bodyAsText(), "not_merged")
        }
    }

    @Test
    fun legacyAccountPutCannotApproveACardWithoutALimit(): Unit = serve(
        accounts = stub("listActiveAccounts" to { _ -> listOf(account().copy(isApproved = false)) })
    ) {
        val response: HttpResponse = client.put("/api/v1/accounts/$otherId") {
            authorized(
                """{"displayName":"Card","creditLimitMinor":null,"rewardBaseBps":null,""" +
                    """"rewardCategoryJson":null,"colorHex":null,"isArchived":false,"isApproved":true,""" +
                    """"updatedAtEpochMs":101}"""
            )
        }
        assertEquals(HttpStatusCode.BadRequest, response.status)
    }

    @Test
    fun inboxActionsRefuseRowsInTheWrongState(): Unit = serve(
        repository = stub("findTransaction" to { _ -> row(isReviewed = true) })
    ) {
        val body: String = """{"updatedAtEpochMs":101}"""
        assertEquals(HttpStatusCode.UnprocessableEntity, send("/api/v1/inbox/$id/discard", body).status)
        assertEquals(HttpStatusCode.UnprocessableEntity, send("/api/v1/transactions/$id/restore", body).status)
    }

    @Test
    fun fullEditValidatesThenUsesThePhoneSave(): Unit {
        var saved: TransactionCandidateUpdate? = null
        serve(
            repository = stub(
                "findTransaction" to { _ -> row(isReviewed = true) },
                "editAndApprove" to { args -> saved = args[0] as TransactionCandidateUpdate; true },
                "counterpartyIdForTransaction" to { _ -> null }
            ),
            accounts = stub("listActiveAccounts" to { _ -> listOf(account()) })
        ) {
            suspend fun edit(extra: String): HttpStatusCode = client.put("/api/v1/transactions/$id") {
                authorized(
                    """{"amountMinor":700,"type":"DEBIT","channel":"UPI","updatedAtEpochMs":101$extra}"""
                )
            }.status
            assertEquals(HttpStatusCode.BadRequest, edit(""","occurredAtEpochMs":${now + 172_800_000L}"""))
            assertEquals(HttpStatusCode.BadRequest, edit(""","transferCounterpartyAccountId":"$otherId""""))
            assertEquals(HttpStatusCode.BadRequest, edit(""","accountId":"$id""""))
            assertNull(saved)
            assertEquals(HttpStatusCode.OK, edit(""","accountId":"$otherId","merchantName":" Cafe """"))
            assertEquals("Cafe", saved?.merchantName)
            assertEquals(700L, saved?.amountMinor)
        }
    }

    @Test
    fun teachingAnUnreadableAlertFilesIt(): Unit {
        var spans: List<*> = emptyList<TeachSpan>()
        var approved: Boolean = false
        val alert: UnmatchedTeachAlert = UnmatchedTeachAlert(id, "AXISBK", "Rs 50 debited at Kirana")
        serve(
            repository = stub(
                "unmatchedAlertForTeach" to { _ -> alert },
                "teachUnmatchedAlert" to { args -> spans = args[1] as List<*>; true },
                "observeInbox" to { _ -> flowOf(emptyList<TransactionInboxItem>()) },
                "approve" to { _ -> approved = true; true }
            )
        ) {
            val path: String = "/api/v1/alerts/$id/teach"
            assertEquals(
                HttpStatusCode.BadRequest,
                send(path, """{"spans":[{"start":0,"end":999,"slot":"AMOUNT"}]}""").status
            )
            val response: HttpResponse = send(
                path,
                """{"spans":[{"start":3,"end":5,"slot":"AMOUNT"},{"start":6,"end":13,"slot":"DIRECTION"}]}"""
            )
            assertContains(response.bodyAsText(), "\"status\":\"saved\"")
            assertEquals(2, spans.size)
            assertEquals(false, approved)
        }
    }

    @Test
    fun unreadableAlertsSayWhichWordsToPreselect(): Unit {
        serve(
            repository = stub(
                "observeInbox" to { _ ->
                    flowOf(listOf(inboxItem().copy(text = "Rs 50 debited at Kirana", hasParsedTransaction = false)))
                },
                "unmatchedAlertForTeach" to { _ -> UnmatchedTeachAlert(otherId, "AXISBK", "Rs 50 debited at Kirana") }
            )
        ) {
            val body: String = client.get("/api/v1/alerts") { authorized() }.bodyAsText()
            assertContains(body, "\"suggestedDirection\":\"DEBIT\"")
            assertContains(body, "\"suggestedDirectionIndex\":2")
        }
    }

    @Test
    fun payeeEditsAreGatedAndForgetOnlyOwnIdentifiers(): Unit {
        fun payee(kind: String): CounterpartyEntity = CounterpartyEntity(
            id = id, kind = kind, displayName = "Kirana", defaultCategoryId = null, ownAccountId = null,
            createdAtEpochMs = 1L, updatedAtEpochMs = 100L, deletedAtEpochMs = null
        )
        var kind: String = "OWN_ACCOUNT"
        val payees: CounterpartyRepository = stub(
            "find" to { _ -> payee(kind) },
            "listIdentifiers" to { _ -> emptyList<Any>() }
        )
        serve(parity = SyncParityDependencies(counterparties = payees)) {
            val forget: String = "/api/v1/payees/$id/identifiers/forget"
            val body: String = """{"identifierIds":["$otherId"],"updatedAtEpochMs":101}"""
            assertContains(send(forget, body).bodyAsText(), "own_account")
            kind = "MERCHANT"
            assertContains(send(forget, body).bodyAsText(), "unknown_identifier")
            assertEquals(
                HttpStatusCode.Conflict,
                send(forget, """{"identifierIds":["$otherId"],"updatedAtEpochMs":100}""").status
            )
        }
    }

    @Test
    fun cardMergeReportsOverlapAndBadAliasIsRejected(): Unit = serve(
        accounts = stub(
            "listActiveAccounts" to { _ -> listOf(account()) },
            "mergeCard" to { _ -> CardMergeResult.Overlap(42L) }
        )
    ) {
        val merge: HttpResponse = send(
            "/api/v1/accounts/$otherId/merge-into", """{"targetId":"$id","updatedAtEpochMs":101}"""
        )
        assertEquals(HttpStatusCode.UnprocessableEntity, merge.status)
        assertContains(merge.bodyAsText(), "\"periodEndEpochMs\":42")
        assertEquals(
            HttpStatusCode.BadRequest,
            send("/api/v1/accounts/$otherId/identifiers", """{"bankCode":"NOPE","digits":"1234"}""").status
        )
    }

    @Test
    fun partPaymentIsBoundedAndReturnsTheUndo(): Unit {
        val statement: CardStatementEntity = CardStatementEntity(
            id = id, accountId = otherId, sourceAlertId = null, totalDueMinor = 1_000L, minimumDueMinor = null,
            dueDateEpochMs = now, statementDateEpochMs = null, paidMinor = 400L, status = "PARTIAL",
            createdAtEpochMs = 1L, updatedAtEpochMs = 100L, deletedAtEpochMs = null
        )
        serve(
            accounts = stub(
                "observeStatements" to { _ -> flowOf(listOf(statement)) },
                "recordStatementPayment" to { _ -> StatementPaymentUpdate(id, 400L, "PARTIAL", 100L, otherId) }
            )
        ) {
            val path: String = "/api/v1/statements/$id/record-payment"
            assertEquals(HttpStatusCode.BadRequest, send(path, """{"amountMinor":601,"updatedAtEpochMs":101}""").status)
            val paid: HttpResponse = send(path, """{"amountMinor":600,"updatedAtEpochMs":101}""")
            assertEquals(HttpStatusCode.OK, paid.status)
            assertContains(paid.bodyAsText(), "\"handPaymentId\":\"$otherId\"")
        }
    }

    @Test
    fun exportImportAndSettings(): Unit {
        var options: CsvExportOptions? = null
        val settings: SyncPhoneSettings = object : SyncPhoneSettings {
            override var isFamiliarAutoFileEnabled: Boolean = true
            override var areDueRemindersEnabled: Boolean = false
        }
        serve(
            repository = stub(
                "exportLedgerCsv" to { args ->
                    options = args[0] as CsvExportOptions
                    (args[1] as Writer).write("record_kind\n")
                    0
                },
                "importLedgerCsv" to { args ->
                    require((args[0] as Reader).readText() == "ok") { "For input string: \"secret\"" }
                    CsvImportResult(2, 1, 0, 0)
                }
            ),
            parity = SyncParityDependencies(settings = settings)
        ) {
            assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/exports/ledger.csv").status)
            val export: HttpResponse = client.get("/api/v1/exports/ledger.csv?includePending=true") { authorized() }
            assertEquals("record_kind\n", export.bodyAsText())
            assertContains(
                export.headers[HttpHeaders.ContentDisposition].orEmpty(), "ftracker-ledger-2026-07-13.csv"
            )
            assertEquals(CsvExportOptions(includePending = true, privacy = ExportPrivacy.MASKED), options)
            suspend fun import(csv: String): HttpResponse = client.post("/api/v1/imports/ledger") {
                authorized()
                setBody(csv)
            }
            assertContains(import("ok").bodyAsText(), "\"insertedTransactions\":2")
            val bad: HttpResponse = import("bad")
            assertEquals(HttpStatusCode.BadRequest, bad.status)
            assertEquals(false, bad.bodyAsText().contains("secret"))
            assertEquals(
                HttpStatusCode.PayloadTooLarge,
                import("x".repeat(MAX_CSV_IMPORT_BYTES + 1)).status
            )
            val put: HttpResponse = client.put("/api/v1/settings") { authorized("""{"dueRemindersEnabled":true}""") }
            assertEquals(HttpStatusCode.OK, put.status)
            assertEquals(true, settings.areDueRemindersEnabled)
            assertEquals(true, settings.isFamiliarAutoFileEnabled)
        }
    }

    @Test
    fun rulesReplaceKeepsThePayeeLink(): Unit {
        val rules: InMemoryMerchantRuleStore = InMemoryMerchantRuleStore()
        val ruleId: String = "counterparty-$id"
        kotlinx.coroutines.runBlocking {
            rules.replaceRules(listOf(MerchantRuleRow(ruleId, "Kirana", "groceries", 1L, counterpartyId = id)))
        }
        serve(rules = rules) {
            val response: HttpResponse = client.put("/api/v1/rules") {
                authorized("""{"rules":[{"id":"$ruleId","merchantContains":"Kirana","categoryId":"dining"}]}""")
            }
            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals(id, rules.listRules().single().counterpartyId)
        }
    }
}
