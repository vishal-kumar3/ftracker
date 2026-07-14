package com.ftracker.mobile.feature.transactions.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.core.transactions.RegexTransactionParser
import com.ftracker.mobile.core.transactions.TransactionAlertInput
import com.ftracker.mobile.feature.transactions.domain.CategorySyncUpdate
import com.ftracker.mobile.feature.transactions.domain.DeleteSyncUpdate
import com.ftracker.mobile.feature.transactions.domain.SyncMutationResult
import com.ftracker.mobile.feature.transactions.domain.TransactionSyncCursor
import com.ftracker.mobile.feature.transactions.domain.TransactionSyncPage
import kotlinx.coroutines.flow.first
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
class TransactionSyncDaoTest {
    private lateinit var database: FtrackerDatabase
    private lateinit var repository: RoomTransactionInboxRepository
    private val parser: RegexTransactionParser = RegexTransactionParser()
    private val fixedClock: Clock = Clock.fixed(Instant.parse("2026-07-13T12:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp(): Unit {
        val context: Context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, FtrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = RoomTransactionInboxRepository(
            database = database,
            clock = fixedClock
        )
    }

    @After
    fun tearDown(): Unit {
        database.close()
    }

    @Test
    fun listTransactionsForSyncIncludesReviewedTombstonesAndOrdersByCursor(): Unit = runTest {
        val firstId: String = captureAndApprove(
            sourceId = "sync-1",
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET. Avl Bal: Rs. 23,450.00"
        )
        val secondId: String = captureAndApprove(
            sourceId = "sync-2",
            title = "AXISBK",
            text = "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400."
        )
        repository.reject(secondId)
        val page: TransactionSyncPage = repository.listTransactionsForSync(
            cursor = TransactionSyncCursor(),
            limit = 10
        )
        assertEquals(2, page.items.size)
        assertEquals(listOf(firstId, secondId).sorted(), page.items.map { item -> item.id }.sorted())
        assertTrue(page.items.any { item -> item.id == secondId && item.deletedAtEpochMs != null })
        assertNull(page.nextCursor)
    }

    @Test
    fun updateCategoryIfNewerAcceptsNewerAndRejectsEqualOrOlder(): Unit = runTest {
        val transactionId: String = captureAndApprove(
            sourceId = "sync-cat",
            title = "AXISBK",
            text = "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400."
        )
        val applied: SyncMutationResult = repository.updateCategoryIfNewer(
            CategorySyncUpdate(
                transactionId = transactionId,
                categoryId = "dining",
                updatedAtEpochMs = fixedClock.millis() + 1L
            )
        )
        assertEquals(SyncMutationResult.Applied(updatedAtEpochMs = fixedClock.millis() + 1L), applied)
        val stale: SyncMutationResult = repository.updateCategoryIfNewer(
            CategorySyncUpdate(
                transactionId = transactionId,
                categoryId = "groceries",
                updatedAtEpochMs = fixedClock.millis() + 1L
            )
        )
        assertTrue(stale is SyncMutationResult.Conflict)
        val older: SyncMutationResult = repository.updateCategoryIfNewer(
            CategorySyncUpdate(
                transactionId = transactionId,
                categoryId = "travel",
                updatedAtEpochMs = fixedClock.millis()
            )
        )
        assertTrue(older is SyncMutationResult.Conflict)
    }

    @Test
    fun updateCategoryIfNewerRejectsPendingRows(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "sync-pending",
            title = "AXISBK",
            text = "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400."
        )
        repository.capture(input, parser.parseResult(input))
        val transactionId: String = repository.observeInbox().first().first().transactionId!!
        val result: SyncMutationResult = repository.updateCategoryIfNewer(
            CategorySyncUpdate(
                transactionId = transactionId,
                categoryId = "dining",
                updatedAtEpochMs = fixedClock.millis() + 10L
            )
        )
        assertEquals(SyncMutationResult.NotReviewable, result)
    }

    @Test
    fun softDeleteIfNewerAcceptsNewerTimestamp(): Unit = runTest {
        val transactionId: String = captureAndApprove(
            sourceId = "sync-delete",
            title = "AXISBK",
            text = "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400."
        )
        val result: SyncMutationResult = repository.softDeleteIfNewer(
            DeleteSyncUpdate(
                transactionId = transactionId,
                updatedAtEpochMs = fixedClock.millis() + 5L
            )
        )
        assertEquals(SyncMutationResult.Applied(updatedAtEpochMs = fixedClock.millis() + 5L), result)
        val page: TransactionSyncPage = repository.listTransactionsForSync(
            cursor = TransactionSyncCursor(),
            limit = 10
        )
        assertEquals(1, page.items.size)
        assertEquals(fixedClock.millis() + 5L, page.items[0].deletedAtEpochMs)
    }

    private suspend fun captureAndApprove(sourceId: String, title: String, text: String): String {
        val input: TransactionAlertInput = createInput(sourceId = sourceId, title = title, text = text)
        repository.capture(input, parser.parseResult(input))
        val transactionId: String = repository.observeInbox().first()
            .first { item -> item.title == title }
            .transactionId!!
        assertTrue(repository.approve(transactionId))
        return transactionId
    }

    private fun createInput(
        sourceId: String,
        title: String,
        text: String
    ): TransactionAlertInput {
        return TransactionAlertInput(
            sourceId = sourceId,
            sourcePackage = "com.android.messaging",
            title = title,
            text = text,
            postedAtEpochMs = 1_700_000_000_000L
        )
    }
}
