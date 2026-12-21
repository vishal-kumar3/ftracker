package com.ftracker.mobile.feature.transactions.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.core.transactions.CounterpartyIdentifiers
import com.ftracker.mobile.core.transactions.RegexTransactionParser
import com.ftracker.mobile.core.transactions.TransactionAlertInput
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyIdentifierEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.AlertFingerprint
import com.ftracker.mobile.feature.transactions.domain.StatementImportRequest
import com.ftracker.mobile.feature.transactions.domain.StatementImportResult
import com.ftracker.mobile.feature.transactions.domain.StatementImportTxn
import com.ftracker.mobile.feature.transactions.domain.StatementLineMatcher
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class StatementIdentifierLearningTest {
    private lateinit var database: FtrackerDatabase
    private lateinit var repository: RoomTransactionInboxRepository
    private val parser: RegexTransactionParser = RegexTransactionParser()
    private val fixedClock: Clock = Clock.fixed(Instant.parse("2026-07-12T12:00:00Z"), ZoneOffset.UTC)
    private val istNoonEpochMs: Long = LocalDate.of(2026, 7, 12)
        .atTime(12, 0)
        .atZone(StatementLineMatcher.IST)
        .toInstant()
        .toEpochMilli()
    @Before
    fun setUp(): Unit {
        val context: Context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, FtrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = RoomTransactionInboxRepository(database = database, clock = fixedClock)
    }
    @After
    fun tearDown(): Unit {
        database.close()
    }
    @Test
    fun utrMatchLearnsStatementVpa(): Unit = runTest {
        val transactionId: String = captureApproved(
            sourceId = "utr-learn",
            text = "Rs.500.00 debited from A/c XX2468 on 12-JUL for UPI/600000001357-TESTMERC."
        )
        val row: TransactionEntity = database.transactionInboxDao().findTransactionById(transactionId)!!
        assertEquals("600000001357", row.reference)
        val result: StatementImportResult = repository.importStatementTransactions(
            importRequest(
                accountId = row.accountId!!,
                reference = "600000001357",
                amountMinor = 50_000L,
                descriptionRaw = "UPI/DR/600000001357/TESTMERC/SAMP/asha.test@ok/UPI"
            )
        )
        val identifier: CounterpartyIdentifierEntity? =
            database.counterpartyDao().findIdentifierAnyState(CounterpartyIdentifiers.VPA, "asha.test@ok")
        assertEquals(1, result.matched)
        assertEquals(0, result.inserted)
        assertNotNull(identifier)
        assertEquals(row.counterpartyId, identifier!!.counterpartyId)
        assertEquals(CounterpartyIdentifiers.STATEMENT, identifier.source)
        assertEquals(0.5, identifier.confidence, 0.0)
        assertNull(identifier.deletedAtEpochMs)
        assertEquals("TESTMERC", database.transactionInboxDao().findTransactionById(transactionId)!!.merchantName)
        assertEquals("shopping", database.transactionInboxDao().findTransactionById(transactionId)!!.categoryId)
        assertEquals(
            "TESTMERC",
            database.counterpartyDao().findCounterparty(row.counterpartyId!!)!!.displayName
        )
    }
    @Test
    fun istDayMatchLearnsStatementPhone(): Unit = runTest {
        val transactionId: String = captureApproved(
            sourceId = "day-learn",
            text = "Rs.500.00 debited from A/c XX2468 on 12-JUL for UPI/412839-TESTMERC."
        )
        val row: TransactionEntity = database.transactionInboxDao().findTransactionById(transactionId)!!
        val result: StatementImportResult = repository.importStatementTransactions(
            importRequest(
                accountId = row.accountId!!,
                reference = "600000001357",
                amountMinor = 50_000L,
                descriptionRaw = "UPI/DR/600000001357/TESTMERC/SAMP/9000001357/UPI"
            )
        )
        val identifier: CounterpartyIdentifierEntity? =
            database.counterpartyDao().findIdentifierAnyState(CounterpartyIdentifiers.PHONE, "9000001357")
        assertEquals(1, result.matched)
        assertEquals(transactionId, result.matchedIds.single())
        assertNotNull(identifier)
        assertEquals(row.counterpartyId, identifier!!.counterpartyId)
        assertEquals(CounterpartyIdentifiers.STATEMENT, identifier.source)
        assertEquals(0.5, identifier.confidence, 0.0)
    }
    @Test
    fun statementMissDoesNotLearn(): Unit = runTest {
        database.accountDao().insertAccount(bankAccount())
        val result: StatementImportResult = repository.importStatementTransactions(
            importRequest(
                accountId = "acct-2468",
                reference = "600000001357",
                amountMinor = 50_000L,
                descriptionRaw = "UPI/DR/600000001357/TESTMERC/SAMP/asha.test@ok/UPI"
            )
        )
        val miss: TransactionEntity = database.transactionInboxDao().observeActiveTransactions().first().single()
        assertEquals(0, result.matched)
        assertEquals(1, result.inserted)
        assertTrue(TransactionTags.decode(miss.tagsJson).contains(StatementLineMatcher.STATEMENT_ONLY_TAG))
        assertNull(miss.counterpartyId)
        assertNull(database.counterpartyDao().findIdentifierAnyState(CounterpartyIdentifiers.VPA, "asha.test@ok"))
        assertTrue(database.counterpartyDao().listLive().isEmpty())
    }
    @Test
    fun identifierOnAnotherLiveCounterpartyIsSkipped(): Unit = runTest {
        database.counterpartyDao().insertCounterparty(
            CounterpartyEntity("cp-other", "PERSON", "Asha Test", "dining", null, 1L, 1L, null)
        )
        database.counterpartyDao().insertIdentifier(
            CounterpartyIdentifierEntity(
                id = "id-other-vpa",
                counterpartyId = "cp-other",
                idType = CounterpartyIdentifiers.VPA,
                normalizedValue = "asha.test@ok",
                source = "USER",
                confidence = 1.0,
                lastSeenAtEpochMs = 1L,
                createdAtEpochMs = 1L,
                updatedAtEpochMs = 1L,
                deletedAtEpochMs = null
            )
        )
        val transactionId: String = captureApproved(
            sourceId = "conflict-learn",
            text = "Rs.500.00 debited from A/c XX2468 on 12-JUL for UPI/600000001357-TESTMERC."
        )
        val row: TransactionEntity = database.transactionInboxDao().findTransactionById(transactionId)!!
        repository.importStatementTransactions(
            importRequest(
                accountId = row.accountId!!,
                reference = "600000001357",
                amountMinor = 50_000L,
                descriptionRaw = "UPI/DR/600000001357/TESTMERC/SAMP/asha.test@ok/UPI"
            )
        )
        val identifier: CounterpartyIdentifierEntity =
            database.counterpartyDao().findIdentifierAnyState(CounterpartyIdentifiers.VPA, "asha.test@ok")!!
        assertEquals("cp-other", identifier.counterpartyId)
        assertEquals("USER", identifier.source)
        assertEquals(1.0, identifier.confidence, 0.0)
        assertTrue(
            database.counterpartyDao().listIdentifiers(row.counterpartyId!!)
                .none { item -> item.idType == CounterpartyIdentifiers.VPA }
        )
    }
    @Test
    fun userIdentifierIsNotDowngraded(): Unit = runTest {
        val transactionId: String = captureApproved(
            sourceId = "user-keep",
            text = "Rs.500.00 debited from A/c XX2468 on 12-JUL for UPI/600000001357-asha.test@ok."
        )
        val row: TransactionEntity = database.transactionInboxDao().findTransactionById(transactionId)!!
        val before: CounterpartyIdentifierEntity =
            database.counterpartyDao().findIdentifierAnyState(CounterpartyIdentifiers.VPA, "asha.test@ok")!!
        assertEquals("USER", before.source)
        assertEquals(1.0, before.confidence, 0.0)
        repository.importStatementTransactions(
            importRequest(
                accountId = row.accountId!!,
                reference = "600000001357",
                amountMinor = 50_000L,
                descriptionRaw = "UPI/DR/600000001357/TESTMERC/SAMP/asha.test@ok/UPI"
            )
        )
        val after: CounterpartyIdentifierEntity =
            database.counterpartyDao().findIdentifierAnyState(CounterpartyIdentifiers.VPA, "asha.test@ok")!!
        assertEquals(row.counterpartyId, after.counterpartyId)
        assertEquals("USER", after.source)
        assertEquals(1.0, after.confidence, 0.0)
        assertEquals("TESTMERC", database.transactionInboxDao().findTransactionById(transactionId)!!.merchantName)
        assertEquals(
            "TESTMERC",
            database.counterpartyDao().findCounterparty(row.counterpartyId!!)!!.displayName
        )
    }
    private suspend fun captureApproved(sourceId: String, text: String): String {
        val input: TransactionAlertInput = TransactionAlertInput(
            sourceId = sourceId,
            sourcePackage = "com.android.messaging",
            title = "HDFCBK",
            text = text,
            postedAtEpochMs = fixedClock.millis()
        )
        repository.capture(input, parser.parseResult(input))
        val transactionId: String = database.transactionInboxDao().observeActiveTransactions()
            .first()
            .first { row ->
                row.sourceAlertId == database.transactionInboxDao()
                    .findAlertByFingerprint(
                        AlertFingerprint.create(
                            sourcePackage = input.sourcePackage,
                            notificationKey = input.sourceId,
                            title = input.title,
                            text = input.text
                        )
                    )!!.id
            }.id
        val captured: TransactionEntity = database.transactionInboxDao().findTransactionById(transactionId)!!
        assertTrue(
            repository.editAndApprove(
                TransactionCandidateUpdate(
                    transactionId = transactionId,
                    amountMinor = captured.amountMinor,
                    merchantName = "TESTMERC",
                    type = TransactionType.DEBIT,
                    channel = TransactionChannel.UPI,
                    instrumentLastDigits = "2468",
                    accountId = captured.accountId,
                    categoryId = "shopping"
                )
            )
        )
        return transactionId
    }
    private fun importRequest(
        accountId: String,
        reference: String?,
        amountMinor: Long,
        descriptionRaw: String
    ): StatementImportRequest = StatementImportRequest(
        sourceBankCode = "HDFC",
        accountId = accountId,
        statementFromEpochMs = istNoonEpochMs - 86_400_000L,
        statementToEpochMs = istNoonEpochMs,
        transactions = listOf(
            StatementImportTxn(
                occurredAtEpochMs = istNoonEpochMs,
                type = "DEBIT",
                amountMinor = amountMinor,
                currencyCode = "INR",
                channel = "UPI",
                instrumentType = "ACCOUNT",
                instrumentLastDigits = "2468",
                merchantName = "TESTMERC",
                reference = reference,
                availableBalanceMinor = null,
                descriptionRaw = descriptionRaw
            )
        )
    )
    private fun bankAccount(): AccountEntity = AccountEntity(
        id = "acct-2468",
        displayName = "HDFC ••••2468",
        kind = "BANK",
        bankCode = "HDFC",
        lastDigits = "2468",
        currencyCode = "INR",
        creditLimitMinor = null,
        rewardBaseBps = null,
        rewardCategoryJson = null,
        colorHex = null,
        isArchived = false,
        isApproved = true,
        createdAtEpochMs = 1L,
        updatedAtEpochMs = 1L,
        deletedAtEpochMs = null
    )
}
