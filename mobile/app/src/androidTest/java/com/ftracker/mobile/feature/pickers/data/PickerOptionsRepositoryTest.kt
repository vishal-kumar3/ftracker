package com.ftracker.mobile.feature.pickers.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PickerOptionsRepositoryTest {
    private lateinit var database: FtrackerDatabase
    private lateinit var repository: PickerOptionsRepository
    @Before
    fun setUp(): Unit {
        val context: Context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, FtrackerDatabase::class.java).allowMainThreadQueries().build()
        repository = PickerOptionsRepository(database.pickerDao())
    }
    @After
    fun tearDown(): Unit {
        database.close()
    }
    @Test
    fun accountsExcludeArchivedAndMerchantsMergeCaseInsensitively(): Unit = runTest {
        val live: AccountEntity = AccountEntity(
            "card-live", "HDFC ••1357", "CREDIT_CARD", "HDFC", "1357", "INR",
            10000000L, null, null, null, false, true, 1L, 1L, null
        )
        val archived: AccountEntity = live.copy(id = "card-archived", displayName = "Archived", isArchived = true)
        database.accountDao().insertAccount(live)
        database.accountDao().insertAccount(archived)
        database.counterpartyDao().insertCounterparty(
            CounterpartyEntity("cp-1", "MERCHANT", "Asha Test", null, null, 1L, 1L, null)
        )
        val accounts = repository.accounts()
        assertEquals(listOf("card-live"), accounts.map { it.id }.filter { it != "card-archived" })
        assertFalse(accounts.any { it.id == "card-archived" })
        val merchants = repository.merchants()
        assertEquals("Asha Test", merchants.firstOrNull { it.label.lowercase() == "asha test" }?.label)
    }
    @Test
    fun counterpartiesExcludeOwnAccountAndPreferFrequent(): Unit = runTest {
        database.counterpartyDao().insertCounterparty(
            CounterpartyEntity("cp-rare", "PERSON", "Asha Test", null, null, 1L, 1L, null)
        )
        database.counterpartyDao().insertCounterparty(
            CounterpartyEntity("cp-own", "OWN_ACCOUNT", "HDFC ••2468", null, "acct", 1L, 1L, null)
        )
        database.counterpartyDao().insertCounterparty(
            CounterpartyEntity("cp-often", "MERCHANT", "SAMPLE SHOP", null, null, 1L, 1L, null)
        )
        val options = repository.counterparties()
        assertEquals(setOf("cp-rare", "cp-often"), options.mapNotNull { it.id }.toSet())
        assertFalse(options.any { it.id == "cp-own" })
    }
}
