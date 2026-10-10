package com.ftracker.mobile.feature.accounts.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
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
            rewardCategoryJson = null,
            colorHex = null,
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
}
