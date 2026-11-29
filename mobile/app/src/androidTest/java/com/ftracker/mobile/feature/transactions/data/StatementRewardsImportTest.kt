package com.ftracker.mobile.feature.transactions.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity
import com.ftracker.mobile.feature.accounts.data.local.StatementSummaryEntity
import com.ftracker.mobile.feature.accounts.domain.RewardsSummary
import com.ftracker.mobile.feature.accounts.domain.StatementRewards
import com.ftracker.mobile.feature.transactions.domain.StatementImportRequest
import com.ftracker.mobile.feature.transactions.domain.StatementImportTxn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** The import path saves a statement summary and one EARNED entry, once, and writes nothing on a 400. */
@RunWith(AndroidJUnit4::class)
class StatementRewardsImportTest {
    private lateinit var database: FtrackerDatabase
    private lateinit var repository: RoomTransactionInboxRepository
    private val fixedClock: Clock = Clock.fixed(Instant.parse("2026-11-20T06:30:00Z"), ZoneOffset.UTC)
    private val periodEndEpochMs: Long = Instant.parse("2026-11-04T06:30:00Z").toEpochMilli()
    private val inputRewards: StatementRewards = StatementRewards(
        cashbackMinor = 2500L,
        pointsEarned = 120L,
        pointsLabel = "monies",
        interestMinor = null,
        feesMinor = 1000L,
        gstMinor = 180L
    )

    @Before
    fun setUp(): Unit = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, FtrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = RoomTransactionInboxRepository(database = database, clock = fixedClock)
        database.accountDao().insertAccount(account("card-1", "CREDIT_CARD"))
        database.accountDao().insertAccount(account("bank-1", "BANK"))
    }

    @After
    fun tearDown(): Unit {
        database.close()
    }

    @Test
    fun importSavesSummaryAndOneEarnedEntryOnceAcrossReimports(): Unit = runTest {
        repository.importStatementTransactions(request("card-1", inputRewards))
        repository.importStatementTransactions(request("card-1", inputRewards.copy(cashbackMinor = 3000L)))
        val actualSummaries: List<StatementSummaryEntity> = database.accountDao().listStatementSummaries()
        val actualEntries: List<RewardEntryEntity> = database.accountDao().observeRewardEntries().first()
        assertEquals(1, actualSummaries.size)
        assertEquals(3000L, actualSummaries[0].cashbackMinor)
        assertEquals(periodEndEpochMs, actualSummaries[0].periodEndEpochMs)
        assertEquals(1, actualEntries.size)
        assertEquals(RewardsSummary.EARNED, actualEntries[0].kind)
        assertEquals(120L, actualEntries[0].points)
        assertEquals(periodEndEpochMs, actualEntries[0].occurredAtEpochMs)
        assertEquals(actualEntries[0].id, actualSummaries[0].rewardEntryId)
    }

    @Test
    fun rewardsIntoBankAccountFailBeforeAnyWrite(): Unit = runTest {
        val actualError: Throwable? = runCatching {
            repository.importStatementTransactions(request("bank-1", inputRewards))
        }.exceptionOrNull()
        assertTrue(actualError is IllegalArgumentException)
        assertTrue(database.accountDao().listStatementSummaries().isEmpty())
        assertTrue(database.accountDao().observeRewardEntries().first().isEmpty())
        database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM transactions").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
    }

    private fun request(accountId: String, rewards: StatementRewards): StatementImportRequest = StatementImportRequest(
        sourceBankCode = "SLICE",
        accountId = accountId,
        statementFromEpochMs = periodEndEpochMs - 30L * 86_400_000L,
        statementToEpochMs = periodEndEpochMs,
        transactions = listOf(
            StatementImportTxn(
                occurredAtEpochMs = periodEndEpochMs - 86_400_000L,
                type = "DEBIT",
                amountMinor = 40_000L,
                currencyCode = "INR",
                channel = "CARD",
                instrumentType = "CREDIT_CARD",
                instrumentLastDigits = "1234",
                merchantName = "Sample cafe",
                reference = null,
                availableBalanceMinor = null,
                descriptionRaw = "Spend · Sample cafe"
            )
        ),
        rewards = rewards
    )

    private fun account(id: String, kind: String): AccountEntity = AccountEntity(
        id = id, displayName = "SLICE ••••1234", kind = kind, bankCode = "SLICE", lastDigits = "1234",
        currencyCode = "INR", creditLimitMinor = 10_000_000L, rewardBaseBps = null, rewardCategoryJson = null,
        colorHex = null, isArchived = false, isApproved = true, createdAtEpochMs = 1L, updatedAtEpochMs = 1L,
        deletedAtEpochMs = null
    )
}
