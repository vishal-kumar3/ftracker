package com.ftracker.mobile.core.network

import com.ftracker.mobile.feature.transactions.domain.AnnotationsSyncUpdate
import com.ftracker.mobile.feature.transactions.domain.CategorySyncUpdate
import com.ftracker.mobile.feature.transactions.domain.DeleteSyncUpdate
import com.ftracker.mobile.feature.transactions.domain.StatementImportRequest
import com.ftracker.mobile.feature.transactions.domain.StatementImportResult
import com.ftracker.mobile.feature.transactions.domain.SyncMutationResult
import com.ftracker.mobile.feature.transactions.domain.ManualTransactionCreate
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import com.ftracker.mobile.feature.transactions.domain.TransactionSyncCursor
import com.ftracker.mobile.feature.transactions.domain.TransactionSyncItem
import com.ftracker.mobile.feature.transactions.domain.TransactionSyncPage
import com.ftracker.mobile.feature.accounts.domain.AccountCreateRequest
import com.ftracker.mobile.feature.accounts.domain.AccountMetadataUpdate
import com.ftracker.mobile.feature.accounts.domain.AccountStatementDay
import com.ftracker.mobile.feature.accounts.domain.AccountSyncItem
import com.ftracker.mobile.feature.accounts.domain.StatementSyncItem
import com.ftracker.mobile.core.transactions.TransactionAlertInput
import com.ftracker.mobile.core.transactions.TransactionParseResult
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.transactions.TransactionChannel
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.options
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.io.Writer
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SyncApiTest {
    private val fixedClock: Clock = Clock.fixed(Instant.parse("2026-07-13T12:00:00Z"), ZoneOffset.UTC)
    private val transactionId: String = "11111111-1111-1111-1111-111111111111"

    @Test
    fun statementPaymentMapsApplied(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        val statementId: String = "22222222-2222-2222-2222-222222222222"
        application {
            configureSyncApi(
                repository = FakeRepository(),
                accountRepository = FakeAccountRepository(
                    paymentResult = SyncMutationResult.Applied(updatedAtEpochMs = 42L)
                ),
                syncPin = pin,
                clock = fixedClock
            )
        }
        val response = client.put("/api/v1/statements/$statementId/payment") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {"paidMinor":10000,"status":"PAID","updatedAtEpochMs":42}
                """.trimIndent()
            )
        }
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.bodyAsText().contains("\"updatedAtEpochMs\":42"))
    }

    @Test
    fun rewardRoutesValidateAndReturnTheEntry(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        val accounts: FakeAccountRepository = FakeAccountRepository()
        application {
            configureSyncApi(repository = FakeRepository(), accountRepository = accounts, syncPin = pin, clock = fixedClock)
        }
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/rewards").status)
        suspend fun post(kind: String): io.ktor.client.statement.HttpResponse = client.post("/api/v1/rewards") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody("""{"accountId":"$transactionId","kind":"$kind","points":800,"occurredAtEpochMs":5}""")
        }
        val created = post("EARNED")
        assertEquals(HttpStatusCode.Created, created.status)
        assertTrue(created.bodyAsText().contains("\"id\":\"33333333-3333-3333-3333-333333333333\""))
        assertEquals(HttpStatusCode.BadRequest, post("BONUS").status)
        suspend fun putValue(body: String): HttpStatusCode = client.put("/api/v1/rewards/value/$transactionId") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody(body)
        }.status
        assertEquals(HttpStatusCode.NoContent, putValue("""{"pointValueMilliRupees":250}"""))
        assertEquals(250, accounts.lastPointValue)
        assertEquals(HttpStatusCode.BadRequest, putValue("""{"pointValueMilliRupees":0}"""))
        assertEquals(HttpStatusCode.NoContent, putValue("{}"))
        assertNull(accounts.lastPointValue)
        val deleted = client.delete("/api/v1/rewards/$transactionId") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
        }
        assertEquals(HttpStatusCode.NotFound, deleted.status)
    }

    @Test
    fun accountStatementDayIsOptionalOnSync(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        val accounts: FakeAccountRepository = FakeAccountRepository(
            accountItems = listOf(
                AccountSyncItem(
                    id = transactionId, displayName = "AXIS ••••1234", kind = "CREDIT_CARD", bankCode = "AXIS",
                    lastDigits = "1234", currencyCode = "INR", creditLimitMinor = 10_000_000L, rewardBaseBps = 100,
                    rewardCategoryJson = "{\"dining\":500}", colorHex = null, isArchived = false, isApproved = true,
                    updatedAtEpochMs = 1L, deletedAtEpochMs = null, statementDay = 4,
                    utilizationTargetPercent = 40
                )
            ),
            mutationResult = SyncMutationResult.Applied(updatedAtEpochMs = 50L)
        )
        application {
            configureSyncApi(
                repository = FakeRepository(),
                accountRepository = accounts,
                syncPin = pin,
                clock = fixedClock
            )
        }
        val now: Long = fixedClock.millis()
        val listed = client.get("/api/v1/accounts") { header(HttpHeaders.Authorization, "Bearer $pinValue") }
        assertEquals(HttpStatusCode.OK, listed.status)
        assertTrue(listed.bodyAsText().contains("\"statementDay\":4"))
        assertTrue(listed.bodyAsText().contains("\"utilizationTargetPercent\":40"))
        suspend fun put(extra: String): HttpStatusCode = client.put("/api/v1/accounts/$transactionId") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody(
                """{"displayName":"AXIS ••••1234","creditLimitMinor":10000000,"rewardBaseBps":100,""" +
                    """"rewardCategoryJson":"{\"dining\":500}","colorHex":null,"isArchived":false,""" +
                    """"isApproved":true,"updatedAtEpochMs":$now$extra}"""
            )
        }.status
        // An older client omits the key: the phone keeps its stored day.
        assertEquals(HttpStatusCode.OK, put(""))
        assertEquals(AccountStatementDay.UNCHANGED, accounts.lastUpdate?.statementDay)
        assertEquals("{\"dining\":500}", accounts.lastUpdate?.rewardCategoryJson)
        assertEquals(HttpStatusCode.OK, put(",\"statementDay\":null"))
        assertNull(accounts.lastUpdate?.statementDay)
        assertEquals(HttpStatusCode.OK, put(",\"statementDay\":5"))
        assertEquals(5, accounts.lastUpdate?.statementDay)
        assertEquals(HttpStatusCode.BadRequest, put(",\"statementDay\":40"))
        // The internal UNCHANGED sentinel (0) and other non-days never pass as "unchanged".
        assertEquals(HttpStatusCode.BadRequest, put(",\"statementDay\":0"))
        assertEquals(HttpStatusCode.BadRequest, put(",\"statementDay\":-1"))
        assertEquals(HttpStatusCode.BadRequest, put(",\"statementDay\":\"5\""))
        assertEquals(HttpStatusCode.BadRequest, put(",\"statementDay\":5.5"))
        assertEquals(5, accounts.lastUpdate?.statementDay)
        suspend fun post(day: Int): HttpStatusCode = client.post("/api/v1/accounts/$transactionId") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody(
                """{"displayName":"AXIS ••••1234","kind":"CREDIT_CARD","bankCode":"AXIS","lastDigits":"1234",""" +
                    """"updatedAtEpochMs":$now,"statementDay":$day}"""
            )
        }.status
        assertEquals(HttpStatusCode.OK, post(5))
        assertEquals(5, accounts.lastCreate?.statementDay)
        assertEquals(HttpStatusCode.BadRequest, post(0))
    }

    @Test
    fun healthIsPublic(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock).also { value -> value.rotate() }
        application {
            configureSyncApi(
                repository = FakeRepository(),
                accountRepository = FakeAccountRepository(),
                syncPin = pin,
                clock = fixedClock
            )
        }
        val response = client.get("/api/v1/health")
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.bodyAsText().contains("ok"))
    }

    @Test
    fun postTransactionsCreatesManualSpend(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        val repository: FakeRepository = FakeRepository()
        application {
            configureSyncApi(
                repository = repository,
                accountRepository = FakeAccountRepository(),
                syncPin = pin,
                clock = fixedClock
            )
        }
        val response = client.post("/api/v1/transactions") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {"amountMinor":12000,"merchantName":"Kirana","type":"DEBIT","channel":"UNKNOWN"}
                """.trimIndent()
            )
        }
        assertEquals(HttpStatusCode.Created, response.status)
        assertTrue(response.bodyAsText().contains("\"amountMinor\":12000"))
        assertTrue(response.bodyAsText().contains("Kirana"))
        val created: ManualTransactionCreate? = repository.created
        assertEquals(12000L, created?.amountMinor)
        assertEquals(TransactionType.DEBIT, created?.type)
        assertEquals("Kirana", created?.merchantName)
    }

    @Test
    fun transactionsRequireBearerPin(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock).also { value -> value.rotate() }
        application {
            configureSyncApi(
                repository = FakeRepository(),
                accountRepository = FakeAccountRepository(),
                syncPin = pin,
                clock = fixedClock
            )
        }
        val response = client.get("/api/v1/transactions")
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun transactionsReturnPageWithAuth(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        application {
            configureSyncApi(
                repository = FakeRepository(items = listOf(sampleItem())),
                accountRepository = FakeAccountRepository(),
                syncPin = pin,
                clock = fixedClock
            )
        }
        val response = client.get("/api/v1/transactions") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
        }
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.bodyAsText().contains(transactionId))
    }

    @Test
    fun transactionsExposePossibleDuplicateFlag(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        application {
            configureSyncApi(
                repository = FakeRepository(items = listOf(sampleItem().copy(isPossibleDuplicate = true))),
                accountRepository = FakeAccountRepository(),
                syncPin = pin,
                clock = fixedClock
            )
        }
        val response = client.get("/api/v1/transactions") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
        }
        assertTrue(response.bodyAsText().contains("\"isPossibleDuplicate\":true"))
    }

    @Test
    fun statementsExposeOverdueAndOriginalDueDate(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        val dueDateEpochMs: Long = Instant.parse("2026-07-12T00:00:00Z").toEpochMilli()
        application {
            configureSyncApi(
                repository = FakeRepository(),
                accountRepository = FakeAccountRepository(
                    statementItems = listOf(
                        StatementSyncItem(
                            id = "44444444-4444-4444-4444-444444444444",
                            accountId = "account-1",
                            totalDueMinor = 10000L,
                            minimumDueMinor = 1000L,
                            dueDateEpochMs = dueDateEpochMs,
                            statementDateEpochMs = null,
                            paidMinor = 0L,
                            status = "OPEN",
                            updatedAtEpochMs = 1L,
                            deletedAtEpochMs = null
                        )
                    )
                ),
                syncPin = pin,
                clock = fixedClock
            )
        }
        val response = client.get("/api/v1/statements") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
        }
        assertTrue(response.bodyAsText().contains("\"isOverdue\":true"))
        assertTrue(response.bodyAsText().contains("\"dueDateEpochMs\":$dueDateEpochMs"))
    }

    @Test
    fun wrongPinIsUnauthorized(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock).also { value -> value.rotate() }
        application {
            configureSyncApi(
                repository = FakeRepository(),
                accountRepository = FakeAccountRepository(),
                syncPin = pin,
                clock = fixedClock
            )
        }
        val response = client.get("/api/v1/transactions") {
            header(HttpHeaders.Authorization, "Bearer 0000")
        }
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun categoryUpdateMapsConflict(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        application {
            configureSyncApi(
                repository = FakeRepository(
                    categoryResult = SyncMutationResult.Conflict(currentUpdatedAtEpochMs = 10L)
                ),
                accountRepository = FakeAccountRepository(),
                syncPin = pin,
                clock = fixedClock
            )
        }
        val response = client.put("/api/v1/transactions/$transactionId/category") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody("""{"categoryId":"dining","updatedAtEpochMs":5}""")
        }
        assertEquals(HttpStatusCode.Conflict, response.status)
    }

    @Test
    fun invalidLimitIsBadRequest(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        application {
            configureSyncApi(
                repository = FakeRepository(),
                accountRepository = FakeAccountRepository(),
                syncPin = pin,
                clock = fixedClock
            )
        }
        val response = client.get("/api/v1/transactions?limit=0") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
        }
        assertEquals(HttpStatusCode.BadRequest, response.status)
    }

    @Test
    fun deleteMapsApplied(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        application {
            configureSyncApi(
                repository = FakeRepository(
                    deleteResult = SyncMutationResult.Applied(updatedAtEpochMs = 20L)
                ),
                accountRepository = FakeAccountRepository(),
                syncPin = pin,
                clock = fixedClock
            )
        }
        val response = client.delete("/api/v1/transactions/$transactionId") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody("""{"updatedAtEpochMs":20}""")
        }
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.bodyAsText().contains("20"))
    }

    @Test
    fun statementImportMapsResultAndIsIdempotent(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        val accountId: String = "33333333-3333-3333-3333-333333333333"
        val repository: FakeRepository = FakeRepository(
            importResult = StatementImportResult(
                inserted = 2,
                matched = 0,
                skippedDuplicate = 0,
                duplicateIds = emptyList(),
                matchedIds = emptyList(),
                missed = emptyList()
            )
        )
        application {
            configureSyncApi(
                repository = repository,
                accountRepository = FakeAccountRepository(),
                syncPin = pin,
                clock = fixedClock
            )
        }
        val body: String =
            """
            {
              "sourceBankCode":"SBI",
              "accountId":"$accountId",
              "statementFromEpochMs":1,
              "statementToEpochMs":2,
              "transactions":[
                {
                  "occurredAtEpochMs":10,
                  "type":"DEBIT",
                  "amountMinor":100,
                  "currencyCode":"INR",
                  "channel":"UPI",
                  "instrumentType":"ACCOUNT",
                  "instrumentLastDigits":"7310",
                  "merchantName":"amazon",
                  "reference":"600000000001",
                  "availableBalanceMinor":464668,
                  "descriptionRaw":"UPI/DR/600000000001/amazon"
                },
                {
                  "occurredAtEpochMs":11,
                  "type":"CREDIT",
                  "amountMinor":109900,
                  "currencyCode":"INR",
                  "channel":"UPI",
                  "instrumentType":"ACCOUNT",
                  "instrumentLastDigits":"7310",
                  "merchantName":null,
                  "reference":"600000000006",
                  "availableBalanceMinor":512568,
                  "descriptionRaw":"UPI/ONRF/600000000006/080326"
                }
              ]
            }
            """.trimIndent()
        val first = client.post("/api/v1/imports/statements") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        assertEquals(HttpStatusCode.OK, first.status)
        assertTrue(first.bodyAsText().contains("\"inserted\":2"))
        assertTrue(first.bodyAsText().contains("\"matched\":0"))
        assertEquals(1, repository.importCalls)
        repository.importResult = StatementImportResult(
            inserted = 0,
            matched = 0,
            skippedDuplicate = 2,
            duplicateIds = listOf(transactionId),
            matchedIds = emptyList(),
            missed = emptyList()
        )
        val second = client.post("/api/v1/imports/statements") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        assertEquals(HttpStatusCode.OK, second.status)
        assertTrue(second.bodyAsText().contains("\"skippedDuplicate\":2"))
        assertEquals(2, repository.importCalls)
    }

    @Test
    fun statementImportAcceptsSliceAndRejectsUnknownBank(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        val repository: FakeRepository = FakeRepository(
            importResult = StatementImportResult(
                inserted = 1,
                matched = 0,
                skippedDuplicate = 0,
                duplicateIds = emptyList(),
                matchedIds = emptyList(),
                missed = emptyList()
            )
        )
        application {
            configureSyncApi(
                repository = repository,
                accountRepository = FakeAccountRepository(),
                syncPin = pin,
                clock = fixedClock
            )
        }
        val bodyFor: (String) -> String = { bank: String ->
            """
            {"sourceBankCode":"$bank","accountId":"33333333-3333-3333-3333-333333333333",
             "transactions":[{"occurredAtEpochMs":10,"type":"DEBIT","amountMinor":4000,"channel":"UPI",
             "instrumentType":"CREDIT_CARD","descriptionRaw":"Spend · Sample cafe"}]}
            """.trimIndent()
        }
        val slice = client.post("/api/v1/imports/statements") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody(bodyFor("SLICE"))
        }
        assertEquals(HttpStatusCode.OK, slice.status)
        val unknown = client.post("/api/v1/imports/statements") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody(bodyFor("NOPE"))
        }
        assertEquals(HttpStatusCode.BadRequest, unknown.status)
        assertEquals(1, repository.importCalls)
    }

    @Test
    fun statementImportCarriesRewardsAndNeedsAPeriod(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        val repository: FakeRepository = FakeRepository()
        application {
            configureSyncApi(
                repository = repository,
                accountRepository = FakeAccountRepository(),
                syncPin = pin,
                clock = fixedClock
            )
        }
        val bodyFor: (String) -> String = { period: String ->
            """
            {"sourceBankCode":"SLICE","accountId":"33333333-3333-3333-3333-333333333333",$period
             "transactions":[{"occurredAtEpochMs":10,"type":"DEBIT","amountMinor":4000,"channel":"CARD",
             "instrumentType":"CREDIT_CARD","descriptionRaw":"Spend · Sample cafe"}],
             "rewards":{"cashbackMinor":2500,"pointsEarned":120,"pointsLabel":"monies","interestMinor":null,
             "feesMinor":1000,"gstMinor":180}}
            """.trimIndent()
        }
        val ok = client.post("/api/v1/imports/statements") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody(bodyFor("\"statementFromEpochMs\":5,\"statementToEpochMs\":20,"))
        }
        assertEquals(HttpStatusCode.OK, ok.status)
        val expected = com.ftracker.mobile.feature.accounts.domain.StatementRewards(
            cashbackMinor = 2500L, pointsEarned = 120L, pointsLabel = "monies",
            interestMinor = null, feesMinor = 1000L, gstMinor = 180L
        )
        assertEquals(expected, repository.lastImport?.rewards)
        val noPeriod = client.post("/api/v1/imports/statements") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody(bodyFor(""))
        }
        assertEquals(HttpStatusCode.BadRequest, noPeriod.status)
        assertEquals(1, repository.importCalls)
    }

    @Test
    fun rewardStatementsListsSummaries(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        val accounts: FakeAccountRepository = FakeAccountRepository()
        accounts.summaries = listOf(
            com.ftracker.mobile.feature.accounts.data.local.StatementSummaryEntity(
                id = "s1", accountId = "card-a", sourceBankCode = "HDFC", periodStartEpochMs = 5L,
                periodEndEpochMs = 20L, cashbackMinor = 2500L, pointsEarned = null, pointsLabel = null,
                interestMinor = 0L, feesMinor = null, gstMinor = 180L, rewardEntryId = null,
                createdAtEpochMs = 30L, updatedAtEpochMs = 30L
            )
        )
        application {
            configureSyncApi(
                repository = FakeRepository(),
                accountRepository = accounts,
                syncPin = pin,
                clock = fixedClock
            )
        }
        val response = client.get("/api/v1/rewards/statements") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
        }
        assertEquals(HttpStatusCode.OK, response.status)
        val text: String = response.bodyAsText()
        assertTrue(text.contains("\"periodEndEpochMs\":20"))
        assertTrue(text.contains("\"feesMinor\":null"))
        assertTrue(text.contains("\"gstMinor\":180"))
    }

    @Test
    fun annotationsUpdateApplies(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        val repository = FakeRepository(
            annotationsResult = SyncMutationResult.Applied(updatedAtEpochMs = 99L)
        )
        application {
            configureSyncApi(
                repository = repository,
                accountRepository = FakeAccountRepository(),
                syncPin = pin,
                clock = fixedClock
            )
        }
        val response = client.put("/api/v1/transactions/$transactionId/annotations") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {"note":"client dinner","tags":["work","reimburse"],"updatedAtEpochMs":99}
                """.trimIndent()
            )
        }
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.bodyAsText().contains("\"updatedAtEpochMs\":99"))
        assertEquals(1, repository.annotationsCalls)
    }

    @Test
    fun rulesReplaceAndList(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        val store: com.ftracker.mobile.feature.rules.domain.InMemoryMerchantRuleStore =
            com.ftracker.mobile.feature.rules.domain.InMemoryMerchantRuleStore()
        val ruleId: String = "33333333-3333-3333-3333-333333333333"
        application {
            configureSyncApi(
                repository = FakeRepository(),
                accountRepository = FakeAccountRepository(),
                syncPin = pin,
                clock = fixedClock,
                ruleStore = store
            )
        }
        val put = client.put("/api/v1/rules") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {"rules":[{"id":"$ruleId","merchantContains":"dominos","categoryId":"dining"}]}
                """.trimIndent()
            )
        }
        assertEquals(HttpStatusCode.OK, put.status)
        assertTrue(put.bodyAsText().contains("\"merchantContains\":\"dominos\""))
        val listed = client.get("/api/v1/rules") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
        }
        assertEquals(HttpStatusCode.OK, listed.status)
        assertTrue(listed.bodyAsText().contains(ruleId))
    }

    @Test
    fun budgetsReplaceAndList(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        val store: com.ftracker.mobile.feature.budgets.domain.InMemoryCategoryBudgetStore =
            com.ftracker.mobile.feature.budgets.domain.InMemoryCategoryBudgetStore()
        application {
            configureSyncApi(
                repository = FakeRepository(),
                accountRepository = FakeAccountRepository(),
                syncPin = pin,
                clock = fixedClock,
                budgetStore = store
            )
        }
        val empty = client.get("/api/v1/budgets") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
        }
        assertEquals(HttpStatusCode.OK, empty.status)
        assertTrue(empty.bodyAsText().contains("\"items\":[]"))
        val put = client.put("/api/v1/budgets") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {"budgets":[{"categoryId":"dining","amountMinor":500000},{"categoryId":"groceries","amountMinor":300000}]}
                """.trimIndent()
            )
        }
        assertEquals(HttpStatusCode.OK, put.status)
        assertTrue(put.bodyAsText().contains("\"categoryId\":\"dining\""))
        assertTrue(put.bodyAsText().contains("\"updatedAtEpochMs\":1783944000000"))
        val listed = client.get("/api/v1/budgets") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
        }
        assertEquals(HttpStatusCode.OK, listed.status)
        assertTrue(listed.bodyAsText().contains("\"amountMinor\":500000"))
        assertTrue(listed.bodyAsText().contains("\"amountMinor\":300000"))
        val cleared = client.put("/api/v1/budgets") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody("""{"budgets":[]}""")
        }
        assertEquals(HttpStatusCode.OK, cleared.status)
        assertTrue(cleared.bodyAsText().contains("\"items\":[]"))
    }

    @Test
    fun categoriesReplaceAndList(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        val store: com.ftracker.mobile.feature.transactions.domain.InMemoryCategoryStore =
            com.ftracker.mobile.feature.transactions.domain.InMemoryCategoryStore()
        application {
            configureSyncApi(
                repository = FakeRepository(),
                accountRepository = FakeAccountRepository(),
                syncPin = pin,
                clock = fixedClock,
                categoryStore = store
            )
        }
        val empty = client.get("/api/v1/categories") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
        }
        assertEquals(HttpStatusCode.OK, empty.status)
        assertTrue(empty.bodyAsText().contains("\"items\":[]"))
        val put = client.put("/api/v1/categories") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {"categories":[{"id":"dining","label":"Dining","position":0,"isBuiltIn":true},{"id":"pets","label":"Pets","position":1,"isBuiltIn":false}]}
                """.trimIndent()
            )
        }
        assertEquals(HttpStatusCode.OK, put.status)
        assertTrue(put.bodyAsText().contains("\"id\":\"pets\""))
        val listed = client.get("/api/v1/categories") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
        }
        assertEquals(HttpStatusCode.OK, listed.status)
        assertTrue(listed.bodyAsText().contains("\"label\":\"Pets\""))
        val duplicate = client.put("/api/v1/categories") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody(
                """
                {"categories":[{"id":"dining","label":"Dining","position":0,"isBuiltIn":true},{"id":"dining","label":"Food","position":1,"isBuiltIn":false}]}
                """.trimIndent()
            )
        }
        assertEquals(HttpStatusCode.BadRequest, duplicate.status)
    }

    @Test
    fun categoriesEmoji_getIncludes_putWithoutKeeps_putSetsClears_invalidIs400(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock)
        val pinValue: String = pin.rotate()
        val store: com.ftracker.mobile.feature.transactions.domain.InMemoryCategoryStore =
            com.ftracker.mobile.feature.transactions.domain.InMemoryCategoryStore()
        store.replaceAll(
            listOf(
                com.ftracker.mobile.feature.transactions.domain.LedgerCategory(
                    "gym", "Gym", 0, isBuiltIn = false, updatedAtEpochMs = 0L, emoji = "🏋️"
                )
            )
        )
        application {
            configureSyncApi(
                repository = FakeRepository(),
                accountRepository = FakeAccountRepository(),
                syncPin = pin,
                clock = fixedClock,
                categoryStore = store
            )
        }
        suspend fun put(json: String) = client.put("/api/v1/categories") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
            contentType(ContentType.Application.Json)
            setBody(json)
        }
        val listed = client.get("/api/v1/categories") {
            header(HttpHeaders.Authorization, "Bearer $pinValue")
        }
        assertTrue(listed.bodyAsText().contains("\"emoji\":\"🏋️\""))
        val legacy = put("""{"categories":[{"id":"gym","label":"Fitness","position":0,"isBuiltIn":false}]}""")
        assertEquals(HttpStatusCode.OK, legacy.status)
        assertEquals("🏋️", store.listCategories().single().emoji)
        val explicitNull = put("""{"categories":[{"id":"gym","label":"Fitness","position":0,"isBuiltIn":false,"emoji":null}]}""")
        assertEquals(HttpStatusCode.OK, explicitNull.status)
        assertEquals("🏋️", store.listCategories().single().emoji)
        val set = put("""{"categories":[{"id":"gym","label":"Fitness","position":0,"isBuiltIn":false,"emoji":"⛽"}]}""")
        assertEquals(HttpStatusCode.OK, set.status)
        assertTrue(set.bodyAsText().contains("\"emoji\":\"⛽\""))
        val cleared = put("""{"categories":[{"id":"gym","label":"Fitness","position":0,"isBuiltIn":false,"emoji":""}]}""")
        assertEquals(HttpStatusCode.OK, cleared.status)
        assertNull(store.listCategories().single().emoji)
        val twoGlyphs = put("""{"categories":[{"id":"gym","label":"Fitness","position":0,"isBuiltIn":false,"emoji":"☕🍺"}]}""")
        assertEquals(HttpStatusCode.BadRequest, twoGlyphs.status)
        val builtIn = put("""{"categories":[{"id":"dining","label":"Dining","position":0,"isBuiltIn":true,"emoji":"🍔"}]}""")
        assertEquals(HttpStatusCode.BadRequest, builtIn.status)
    }

    @Test
    fun corsPreflightAllowsViteOrigin(): Unit = testApplication {
        val pin: SyncPin = SyncPin(clock = fixedClock).also { value -> value.rotate() }
        application {
            configureSyncApi(
                repository = FakeRepository(),
                accountRepository = FakeAccountRepository(),
                syncPin = pin,
                clock = fixedClock
            )
        }
        val response = client.options("/api/v1/health") {
            header(HttpHeaders.Origin, "http://localhost:5173")
            header(HttpHeaders.AccessControlRequestMethod, "GET")
            header(HttpHeaders.AccessControlRequestHeaders, HttpHeaders.Authorization)
        }
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("http://localhost:5173", response.headers[HttpHeaders.AccessControlAllowOrigin])
        val allowHeaders: String = response.headers[HttpHeaders.AccessControlAllowHeaders].orEmpty()
        assertTrue(allowHeaders.contains(HttpHeaders.Authorization, ignoreCase = true))
    }

    private fun sampleItem(): TransactionSyncItem {
        return TransactionSyncItem(
            id = transactionId,
            sourceBankCode = "HDFC",
            type = "DEBIT",
            amountMinor = 45000L,
            currencyCode = "INR",
            channel = "UPI",
            instrumentType = "BANK_ACCOUNT",
            instrumentLastDigits = "1234",
            merchantName = "BIGBASKET",
            reference = "412839",
            availableBalanceMinor = 2345000L,
            occurredAtEpochMs = 1L,
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L,
            deletedAtEpochMs = null,
            categoryId = null,
            accountId = null,
            transferCounterpartyAccountId = null,
            descriptionRaw = "UPI/DR/412839/BIGBASKET"
        )
    }

    private class FakeAccountRepository(
        private val paymentResult: SyncMutationResult = SyncMutationResult.NotFound,
        private val statementItems: List<StatementSyncItem> = emptyList(),
        private val accountItems: List<AccountSyncItem> = emptyList(),
        private val mutationResult: SyncMutationResult = SyncMutationResult.NotFound
    ) : com.ftracker.mobile.feature.accounts.domain.AccountRepository {
        var lastUpdate: AccountMetadataUpdate? = null
        var lastCreate: AccountCreateRequest? = null
        override fun observeAccounts() = flowOf(emptyList<com.ftracker.mobile.feature.accounts.data.local.AccountEntity>())
        override fun observeStatements() =
            flowOf(emptyList<com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity>())
        override fun observeActiveTransactions() =
            flowOf(emptyList<com.ftracker.mobile.feature.transactions.data.local.TransactionEntity>())
        override suspend fun listActiveAccounts() = emptyList<com.ftracker.mobile.feature.accounts.data.local.AccountEntity>()
        override suspend fun createAccount(request: AccountCreateRequest): SyncMutationResult {
            lastCreate = request
            return mutationResult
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
        ): Boolean = true
        override suspend fun updateAccountIfNewer(update: AccountMetadataUpdate): SyncMutationResult {
            lastUpdate = update
            return mutationResult
        }
        override suspend fun mergeCard(source: String, target: String): com.ftracker.mobile.feature.accounts.domain.CardMergeResult = error("not used")
        override suspend fun rejectAccount(accountId: String): Unit = Unit
        override suspend fun rejectAccountIfNewer(
            accountId: String,
            updatedAtEpochMs: Long
        ): SyncMutationResult = SyncMutationResult.NotFound
        override suspend fun markStatementPaid(statementId: String): com.ftracker.mobile.feature.accounts.domain.StatementPaymentUpdate? = null
        override suspend fun reopenStatement(statementId: String): Unit = Unit
        override suspend fun updateStatementPaymentIfNewer(
            update: com.ftracker.mobile.feature.accounts.domain.StatementPaymentUpdate
        ): SyncMutationResult = paymentResult
        override suspend fun listAccountsForSync(
            cursor: TransactionSyncCursor,
            limit: Int
        ) = com.ftracker.mobile.feature.accounts.domain.AccountSyncPage(items = accountItems, nextCursor = null)
        override suspend fun listStatementsForSync(
            cursor: TransactionSyncCursor,
            limit: Int
        ) = com.ftracker.mobile.feature.accounts.domain.StatementSyncPage(items = statementItems, nextCursor = null)
        override suspend fun listOpenStatements() = emptyList<com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity>()
        override suspend fun backfillAccountsFromTransactions(): Unit = Unit
        override suspend fun refreshOverdueStatuses(): Unit = Unit
        override fun observeRewardEntries() = kotlinx.coroutines.flow.flowOf(emptyList<com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity>())
        override suspend fun listRewardEntriesForSync(afterUpdatedAtEpochMs: Long) = emptyList<com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity>()
        var lastPointValue: Int? = null
        override suspend fun setPointValue(accountId: String, pointValueMilliRupees: Int?): Boolean {
            // Mirrors RoomAccountRepository validation so the route's 400 mapping is exercised.
            require(pointValueMilliRupees == null || pointValueMilliRupees in 1..100_000)
            lastPointValue = pointValueMilliRupees
            return true
        }
        override suspend fun addRewardEntry(
            accountId: String,
            kind: String,
            points: Long,
            occurredAtEpochMs: Long,
            note: String?
        ): com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity {
            require(kind in com.ftracker.mobile.feature.accounts.domain.RewardsSummary.KINDS)
            return com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity(
                id = "33333333-3333-3333-3333-333333333333", accountId = accountId, kind = kind, points = points,
                occurredAtEpochMs = occurredAtEpochMs, note = note, createdAtEpochMs = 7L, updatedAtEpochMs = 7L,
                deletedAtEpochMs = null
            )
        }
        override suspend fun deleteRewardEntry(id: String): Boolean = false
        override suspend fun restoreRewardEntry(id: String): Boolean = false
        var summaries: List<com.ftracker.mobile.feature.accounts.data.local.StatementSummaryEntity> = emptyList()
        override fun observeStatementSummaries() = flowOf(summaries)
        override suspend fun listStatementSummaries() = summaries
    }

    private class FakeRepository(
        private val items: List<TransactionSyncItem> = emptyList(),
        private val categoryResult: SyncMutationResult = SyncMutationResult.NotFound,
        private val annotationsResult: SyncMutationResult = SyncMutationResult.NotFound,
        private val deleteResult: SyncMutationResult = SyncMutationResult.NotFound,
        var importResult: StatementImportResult = StatementImportResult(
            inserted = 0,
            matched = 0,
            skippedDuplicate = 0,
            duplicateIds = emptyList(),
            matchedIds = emptyList(),
            missed = emptyList()
        )
    ) : TransactionInboxRepository {
        var importCalls: Int = 0
        var annotationsCalls: Int = 0
        var created: ManualTransactionCreate? = null
        override fun observeInbox(): Flow<List<TransactionInboxItem>> = flowOf(emptyList())
        override suspend fun capture(input: TransactionAlertInput, result: TransactionParseResult): Unit = Unit
        override suspend fun reparseUnmatchedAlerts(): Int = 0
        override suspend fun approve(transactionId: String, categoryId: String?): Boolean = true
        override suspend fun creditCardNeedingLimit(transactionId: String): String? = null
        override suspend fun setCreditLimit(accountId: String, creditLimitMinor: Long): Boolean = false
        override suspend fun editAndApprove(update: TransactionCandidateUpdate): Boolean = true
        override suspend fun createManual(create: ManualTransactionCreate): TransactionSyncItem {
            created = create
            return TransactionSyncItem(
                id = "33333333-3333-3333-3333-333333333333",
                sourceBankCode = null,
                type = create.type.name,
                amountMinor = create.amountMinor,
                currencyCode = "INR",
                channel = create.channel.name,
                instrumentType = "UNKNOWN",
                instrumentLastDigits = create.instrumentLastDigits,
                merchantName = create.merchantName,
                reference = null,
                availableBalanceMinor = null,
                occurredAtEpochMs = create.occurredAtEpochMs ?: 1L,
                createdAtEpochMs = 1L,
                updatedAtEpochMs = 1L,
                deletedAtEpochMs = null,
                categoryId = create.categoryId,
                accountId = create.accountId,
                transferCounterpartyAccountId = null,
                descriptionRaw = create.merchantName,
                note = create.note,
                tags = create.tags
            )
        }
        override suspend fun unapprove(transactionId: String): Boolean = true
        override suspend fun reject(transactionId: String): Boolean = true
        override suspend fun unreject(transactionId: String): Boolean = true
        override suspend fun dismiss(alertId: String): Boolean = true
        override suspend fun undismiss(alertId: String): Boolean = true
        override suspend fun clearInbox(): Int = 0
        override suspend fun exportLedgerCsv(
            options: com.ftracker.mobile.feature.transactions.domain.CsvExportOptions,
            writer: Writer
        ): Int = 0
        override suspend fun exportCardStatementsCsv(
            writer: Writer,
            privacy: com.ftracker.mobile.feature.transactions.domain.ExportPrivacy
        ): Int = 0
        override suspend fun listTransactionsForSync(
            cursor: TransactionSyncCursor,
            limit: Int
        ): TransactionSyncPage {
            return TransactionSyncPage(items = items, nextCursor = null)
        }

        override suspend fun updateCategoryIfNewer(update: CategorySyncUpdate): SyncMutationResult {
            return categoryResult
        }

        override suspend fun updateAnnotationsIfNewer(update: AnnotationsSyncUpdate): SyncMutationResult {
            annotationsCalls += 1
            return annotationsResult
        }

        override suspend fun restoreDeleted(transactionId: String): Boolean = false
        override suspend fun softDeleteIfNewer(update: DeleteSyncUpdate): SyncMutationResult {
            return deleteResult
        }

        var lastImport: StatementImportRequest? = null

        override suspend fun importStatementTransactions(request: StatementImportRequest): StatementImportResult {
            importCalls += 1
            lastImport = request
            return importResult
        }
    }
}
