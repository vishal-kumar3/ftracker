package com.ftracker.mobile.feature.accounts.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.domain.StatementPaymentUpdate
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class PartPaymentTest {
    private lateinit var database: FtrackerDatabase
    private lateinit var repository: RoomAccountRepository
    private val fixedClock: Clock = Clock.fixed(Instant.parse("2026-08-13T12:00:00Z"), ZoneOffset.UTC)
    private val nowEpochMs: Long = fixedClock.millis()

    @Before
    fun setUp(): Unit {
        val context: Context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, FtrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = RoomAccountRepository(database = database, clock = fixedClock)
        runTest {
            database.accountDao().insertAccount(
                AccountEntity(
                    id = "acc-test",
                    displayName = "Test card",
                    kind = "CREDIT_CARD",
                    bankCode = "HDFC",
                    lastDigits = "1234",
                    currencyCode = "INR",
                    creditLimitMinor = 100_000L,
                    rewardBaseBps = null,
                    rewardCategoryJson = null,
                    colorHex = null,
                    isArchived = false,
                    isApproved = true,
                    createdAtEpochMs = 1L,
                    updatedAtEpochMs = 1L,
                    deletedAtEpochMs = null
                )
            )
        }
    }

    @After
    fun tearDown(): Unit {
        database.close()
    }

    @Test
    fun recordPartialPaymentReturnsPreviousValueAndKeepsLedgerUnchanged(): Unit = runTest {
        insertStatement(paidMinor = 1_000L, status = "PARTIAL")
        val previous: StatementPaymentUpdate? = repository.recordStatementPayment("st-test", 2_500L)
        val actual: CardStatementEntity = database.accountDao().findStatementById("st-test")!!
        assertEquals(StatementPaymentUpdate("st-test", 1_000L, "PARTIAL", 10L), previous?.copy(handPaymentId = null))
        assertEquals(3_500L, actual.paidMinor)
        assertEquals("PARTIAL", actual.status)
        assertTrue(actual.updatedAtEpochMs > 10L)
    }

    @Test
    fun recordPaymentCapsOverpaymentAtTotalDue(): Unit = runTest {
        insertStatement(paidMinor = 1_000L, status = "PARTIAL")
        repository.recordStatementPayment("st-test", 20_000L)
        val actual: CardStatementEntity = database.accountDao().findStatementById("st-test")!!
        assertEquals(10_000L, actual.paidMinor)
        assertEquals("PAID", actual.status)
    }

    @Test
    fun recordPartialPaymentKeepsOverdueStatus(): Unit = runTest {
        insertStatement(paidMinor = 1_000L, status = "OVERDUE", dueDateEpochMs = nowEpochMs - 1L)
        repository.recordStatementPayment("st-test", 2_500L)
        val actual: CardStatementEntity = database.accountDao().findStatementById("st-test")!!
        assertEquals(3_500L, actual.paidMinor)
        assertEquals("OVERDUE", actual.status)
    }

    @Test
    fun restorePaymentRestoresPriorPaidAndStatusWithNewerTimestamp(): Unit = runTest {
        insertStatement(paidMinor = 1_000L, status = "PARTIAL")
        val previous: StatementPaymentUpdate = repository.recordStatementPayment("st-test", 2_500L)!!
        val changed: CardStatementEntity = database.accountDao().findStatementById("st-test")!!
        repository.restoreStatementPayment(previous)
        val restored: CardStatementEntity = database.accountDao().findStatementById("st-test")!!
        assertEquals(1_000L, restored.paidMinor)
        assertEquals("PARTIAL", restored.status)
        assertTrue(restored.updatedAtEpochMs > changed.updatedAtEpochMs)
    }

    @Test
    fun markFullyPaidAfterPartAndUndoKeepTheHandRecord(): Unit = runTest {
        insertStatement(paidMinor = 0L, status = "OPEN")
        repository.recordStatementPayment("st-test", 2_500L)
        val previous: StatementPaymentUpdate = repository.markStatementPaid("st-test")!!
        assertEquals(10_000L, database.accountDao().findStatementById("st-test")!!.paidMinor)
        repository.restoreStatementPayment(previous)
        assertEquals(2_500L, database.accountDao().findStatementById("st-test")!!.paidMinor)
        assertEquals(1, database.accountDao().listHandPayments("st-test").size)
    }

    @Test
    fun undoingAPartPaymentDeletesItsHandRecord(): Unit = runTest {
        insertStatement(paidMinor = 0L, status = "OPEN")
        repository.restoreStatementPayment(repository.recordStatementPayment("st-test", 2_500L)!!)
        assertEquals(0L, database.accountDao().findStatementById("st-test")!!.paidMinor)
        assertTrue(database.accountDao().listHandPayments("st-test").isEmpty())
    }

    @Test
    fun earlierManualAmountStaysApartSoTheNewPartMatchesItsRepayment(): Unit = runTest {
        insertStatement(paidMinor = 2_000L, status = "PARTIAL")
        val previous: StatementPaymentUpdate = repository.recordStatementPayment("st-test", 1_000L)!!
        val amounts: List<Long> = database.accountDao().listHandPayments("st-test").map { row -> row.amountMinor }
        assertEquals(listOf(1_000L, 2_000L), amounts.sorted())
        repository.restoreStatementPayment(previous)
        assertEquals(2_000L, database.accountDao().findStatementById("st-test")!!.paidMinor)
        assertTrue(database.accountDao().listHandPayments("st-test").isEmpty())
    }

    @Test
    fun invalidPaymentsDoNotChangeStatement(): Unit = runTest {
        insertStatement(paidMinor = 10_000L, status = "PAID")
        assertNull(repository.recordStatementPayment("st-test", 100L))
        assertNull(repository.recordStatementPayment("st-missing", 100L))
        assertNull(repository.recordStatementPayment("st-test", 0L))
        assertEquals(10_000L, database.accountDao().findStatementById("st-test")!!.paidMinor)
    }

    private suspend fun insertStatement(
        paidMinor: Long,
        status: String,
        dueDateEpochMs: Long = nowEpochMs + 86_400_000L
    ): Unit {
        val inserted: Long = database.accountDao().insertStatement(
            CardStatementEntity(
                id = "st-test",
                accountId = "acc-test",
                sourceAlertId = null,
                totalDueMinor = 10_000L,
                minimumDueMinor = 1_000L,
                dueDateEpochMs = dueDateEpochMs,
                statementDateEpochMs = null,
                paidMinor = paidMinor,
                status = status,
                createdAtEpochMs = 1L,
                updatedAtEpochMs = 10L,
                deletedAtEpochMs = null
            )
        )
        assertTrue(inserted > 0L)
    }
}
