package com.ftracker.mobile.feature.accounts.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.AccountCreateRequest
import com.ftracker.mobile.feature.accounts.domain.AccountStatementDay
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class AccountRepositoryUpdateTest {
    private lateinit var database: FtrackerDatabase
    private lateinit var repository: RoomAccountRepository
    private val fixedClock: Clock = Clock.fixed(Instant.parse("2026-08-13T12:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp(): Unit {
        val context: Context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, FtrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = RoomAccountRepository(database = database, clock = fixedClock)
    }

    @After
    fun tearDown(): Unit {
        database.close()
    }

    @Test
    fun updateAccount_setsLastDigitsAndApprovesDetectedCard(): Unit = runTest {
        val inserted: Long = database.accountDao().insertAccount(
            AccountEntity(
                id = "acc-pending",
                displayName = "HDFC",
                kind = "CREDIT_CARD",
                bankCode = "HDFC",
                lastDigits = null,
                currencyCode = "INR",
                creditLimitMinor = null,
                rewardBaseBps = null,
                rewardCategoryJson = null,
                colorHex = null,
                isArchived = false,
                isApproved = false,
                createdAtEpochMs = 1L,
                updatedAtEpochMs = 1L,
                deletedAtEpochMs = null
            )
        )
        assertTrue(inserted > 0L)
        val before: AccountEntity? = database.accountDao().findAccountById("acc-pending")
        assertNotNull(before)
        assertNull(before!!.lastDigits)
        assertFalse(before.isApproved)
        val actualApplied: Boolean = repository.updateAccount(
            accountId = "acc-pending",
            displayName = "HDFC Millennia",
            lastDigits = "4321",
            creditLimitMinor = 150_000_00L,
            rewardBaseBps = null,
            isArchived = false,
            isApproved = true
        )
        assertTrue(actualApplied)
        val after: AccountEntity? = database.accountDao().findAccountById("acc-pending")
        assertNotNull(after)
        assertEquals("4321", after!!.lastDigits)
        assertTrue(after.isApproved)
        assertEquals(150_000_00L, after.creditLimitMinor)
        assertEquals("HDFC Millennia", after.displayName)
    }

    @Test
    fun approvingVagueCardAccountAsCreditCardNeedsALimitAndKeepsTheSameRow(): Unit = runTest {
        database.accountDao().insertAccount(
            AccountEntity(
                id = "acc-vague", displayName = "HDFC ••••2468", kind = "BANK", bankCode = "HDFC", lastDigits = "2468",
                currencyCode = "INR", creditLimitMinor = null, rewardBaseBps = null, rewardCategoryJson = null,
                colorHex = null, isArchived = false, isApproved = false, createdAtEpochMs = 1L, updatedAtEpochMs = 1L,
                deletedAtEpochMs = null
            )
        )
        assertFalse(
            repository.updateAccount(
                accountId = "acc-vague", displayName = "HDFC ••••2468", kind = "CREDIT_CARD", lastDigits = "2468",
                creditLimitMinor = null, rewardBaseBps = null, isArchived = false, isApproved = true
            )
        )
        assertEquals("BANK", database.accountDao().findAccountById("acc-vague")!!.kind)
        assertTrue(
            repository.updateAccount(
                accountId = "acc-vague", displayName = "HDFC ••••2468", kind = "CREDIT_CARD", lastDigits = "2468",
                creditLimitMinor = 100_000_00L, rewardBaseBps = null, isArchived = false, isApproved = true
            )
        )
        val after: AccountEntity = database.accountDao().findAccountById("acc-vague")!!
        assertEquals("CREDIT_CARD", after.kind)
        assertTrue(after.isApproved)
    }

    @Test
    fun updateAccount_keepsRewardCategoryJsonAndEditsStatementDay(): Unit = runTest {
        database.accountDao().insertAccount(
            AccountEntity(
                id = "acc-card",
                displayName = "AXIS ••••1234",
                kind = "CREDIT_CARD",
                bankCode = "AXIS",
                lastDigits = "1234",
                currencyCode = "INR",
                creditLimitMinor = 100_000_00L,
                rewardBaseBps = 100,
                rewardCategoryJson = "{\"dining\":500}",
                colorHex = "#123456",
                isArchived = false,
                isApproved = true,
                createdAtEpochMs = 1L,
                updatedAtEpochMs = 1L,
                deletedAtEpochMs = null
            )
        )
        suspend fun save(kind: String = "CREDIT_CARD", statementDay: Int? = AccountStatementDay.UNCHANGED): AccountEntity {
            assertTrue(
                repository.updateAccount(
                    accountId = "acc-card",
                    displayName = "AXIS ••••1234",
                    kind = kind,
                    creditLimitMinor = 100_000_00L,
                    rewardBaseBps = 150,
                    isArchived = false,
                    isApproved = true,
                    statementDay = statementDay
                )
            )
            return database.accountDao().findAccountById("acc-card")!!
        }
        val withDay: AccountEntity = save(statementDay = 4)
        assertEquals("{\"dining\":500}", withDay.rewardCategoryJson)
        assertEquals("#123456", withDay.colorHex)
        assertEquals(150, withDay.rewardBaseBps)
        assertEquals(4, withDay.statementDay)
        assertEquals(4, save().statementDay)
        assertNull(save(statementDay = null).statementDay)
        save(statementDay = 9)
        val bank: AccountEntity = save(kind = "BANK")
        assertNull(bank.statementDay)
        assertEquals("{\"dining\":500}", bank.rewardCategoryJson)
    }

    @Test
    fun walletAccountCanBeCreated(): Unit = runTest {
        repository.createAccount(
            AccountCreateRequest(
                id = "acc-wallet",
                displayName = "Test wallet",
                kind = "WALLET",
                bankCode = "TEST",
                lastDigits = "1234"
            )
        )
        assertEquals("WALLET", database.accountDao().findAccountById("acc-wallet")!!.kind)
    }

    @Test
    fun accountColorCanBeCreatedAndUpdatedWhileNullKeepsExistingValue(): Unit = runTest {
        repository.createAccount(
            AccountCreateRequest(
                id = "acc-colored",
                displayName = "Test account",
                kind = "BANK",
                bankCode = "TEST",
                lastDigits = "9876",
                colorHex = "#8E2C59"
            )
        )
        assertEquals("#8E2C59", database.accountDao().findAccountById("acc-colored")!!.colorHex)
        assertTrue(
            repository.updateAccount(
                accountId = "acc-colored",
                displayName = "Test account",
                creditLimitMinor = null,
                rewardBaseBps = null,
                isArchived = false,
                isApproved = true,
                colorHex = "#1C6A5D"
            )
        )
        assertEquals("#1C6A5D", database.accountDao().findAccountById("acc-colored")!!.colorHex)
        assertTrue(
            repository.updateAccount(
                accountId = "acc-colored",
                displayName = "Test account",
                creditLimitMinor = null,
                rewardBaseBps = null,
                isArchived = false,
                isApproved = true
            )
        )
        assertEquals("#1C6A5D", database.accountDao().findAccountById("acc-colored")!!.colorHex)
    }
}
