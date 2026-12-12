package com.ftracker.mobile.feature.transactions.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.core.transactions.RegexTransactionParser
import com.ftracker.mobile.core.transactions.TransactionAlertInput
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate
import kotlinx.coroutines.flow.first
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
class CounterpartyLearningTest {
    private lateinit var database: FtrackerDatabase
    private lateinit var repository: RoomTransactionInboxRepository
    private val parser: RegexTransactionParser = RegexTransactionParser()
    private val fixedClock: Clock = Clock.fixed(Instant.parse("2026-07-12T12:00:00Z"), ZoneOffset.UTC)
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
    fun approveLearnsCounterpartyAndDefaultCategory(): Unit = runTest {
        val transactionId: String = capture("learn-1", "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-ashe.test@okaxis.")
        assertTrue(repository.editAndApprove(
            TransactionCandidateUpdate(
                transactionId = transactionId,
                amountMinor = 45_000L,
                merchantName = "Test Cafe",
                type = TransactionType.DEBIT,
                channel = TransactionChannel.UPI,
                instrumentLastDigits = "1234",
                accountId = null,
                categoryId = "dining"
            )
        ))
        val row = database.transactionInboxDao().findTransactionById(transactionId)!!
        val counterparty = database.counterpartyDao().findCounterparty(row.counterpartyId!!)!!
        assertEquals("Test Cafe", counterparty.displayName)
        assertEquals("dining", counterparty.defaultCategoryId)
    }
    @Test
    fun secondCaptureAutofillsCounterpartyCategoryAndKeepsMerchant(): Unit = runTest {
        val firstId: String = capture("autofill-1", "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-ashe.test@okaxis.")
        repository.editAndApprove(
            TransactionCandidateUpdate(
                transactionId = firstId,
                amountMinor = 45_000L,
                merchantName = "Test Cafe",
                type = TransactionType.DEBIT,
                channel = TransactionChannel.UPI,
                instrumentLastDigits = "1234",
                accountId = null,
                categoryId = "dining"
            )
        )
        val secondText: String = "Rs.451.00 debited from A/c XX1234 on 16-APR for UPI/412840-Test Cafe."
        val secondInput: TransactionAlertInput = TransactionAlertInput(
            sourceId = "autofill-2",
            sourcePackage = "com.android.messaging",
            title = "HDFCBK",
            text = secondText,
            postedAtEpochMs = fixedClock.millis()
        )
        assertEquals("Test Cafe", parser.parse(secondInput)?.merchantName)
        val secondId: String = capture("autofill-2", secondText)
        val row = database.transactionInboxDao().findTransactionById(secondId)!!
        val firstCounterpartyId: String = database.transactionInboxDao().findTransactionById(firstId)!!.counterpartyId!!
        assertEquals("dining", row.categoryId)
        assertEquals("Test Cafe", row.merchantName)
        assertEquals(firstCounterpartyId, row.counterpartyId)
    }
    @Test
    fun parserMerchantIsNotOverriddenByCounterpartyDisplayName(): Unit = runTest {
        val firstId: String = capture("merchant-1", "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-ashe.test@okaxis.")
        repository.editAndApprove(
            TransactionCandidateUpdate(
                transactionId = firstId,
                amountMinor = 45_000L,
                merchantName = "Test Cafe",
                type = TransactionType.DEBIT,
                channel = TransactionChannel.UPI,
                instrumentLastDigits = "1234",
                accountId = null,
                categoryId = "dining"
            )
        )
        val secondText: String = "Rs.452.00 debited from A/c XX1234 on 17-APR for UPI/412841-SAMPLE SHOP."
        val secondInput: TransactionAlertInput = TransactionAlertInput(
            sourceId = "merchant-2",
            sourcePackage = "com.android.messaging",
            title = "HDFCBK",
            text = secondText,
            postedAtEpochMs = fixedClock.millis()
        )
        assertEquals("SAMPLE SHOP", parser.parse(secondInput)?.merchantName)
        val parserId: String = capture("merchant-2", secondText)
        val firstCounterpartyId: String = database.transactionInboxDao().findTransactionById(firstId)!!.counterpartyId!!
        val second = database.transactionInboxDao().findTransactionById(parserId)!!
        assertEquals("SAMPLE SHOP", second.merchantName)
        assertNotNull(firstCounterpartyId)
        assertNull(second.counterpartyId)
    }
    @Test
    fun autoApprovedRefundDoesNotTeachCounterpartyCategory(): Unit = runTest {
        val transactionId: String = capture("refund-1", "Rs.450.00 has been refunded to your credit card XX1234 from Test Cafe on 18-Jul-26.")
        val row = database.transactionInboxDao().findTransactionById(transactionId)!!
        assertNull(row.counterpartyId)
        assertEquals("refund", row.categoryId)
        assertNull(database.counterpartyDao().findByIdentifier("NAME_ALIAS", "test cafe"))
    }
    @Test
    fun applyToSimilarLinksNamedRowsAndPreservesExistingCategory(): Unit = runTest {
        val olderNullId: String = capture("similar-old-null", "Rs.451.00 debited from A/c XX1234 on 14-APR for UPI/412840-TEST CAFE.")
        assertTrue(repository.approve(olderNullId, null))
        val olderExistingId: String = capture("similar-old-existing", "Rs.452.00 debited from A/c XX1234 on 13-APR for UPI/412841-TEST CAFE.")
        assertTrue(database.transactionInboxDao().approve(olderExistingId, fixedClock.millis(), "shopping") > 0)
        val firstId: String = capture("similar-1", "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-ashe.test@okaxis.")
        repository.editAndApprove(
            TransactionCandidateUpdate(
                transactionId = firstId,
                amountMinor = 45_000L,
                merchantName = "Test Cafe",
                type = TransactionType.DEBIT,
                channel = TransactionChannel.UPI,
                instrumentLastDigits = "1234",
                accountId = null,
                categoryId = "dining"
            )
        )
        val counterpartyId: String = database.transactionInboxDao().findTransactionById(firstId)!!.counterpartyId!!
        val applied: Int = repository.applyCounterpartyToSimilar(counterpartyId)
        val linkedNull = database.transactionInboxDao().findTransactionById(olderNullId)!!
        val linkedExisting = database.transactionInboxDao().findTransactionById(olderExistingId)!!
        assertEquals(2, applied)
        assertEquals(counterpartyId, linkedNull.counterpartyId)
        assertEquals("dining", linkedNull.categoryId)
        assertEquals(counterpartyId, linkedExisting.counterpartyId)
        assertEquals("shopping", linkedExisting.categoryId)
    }
    private suspend fun capture(sourceId: String, text: String): String {
        val input: TransactionAlertInput = TransactionAlertInput(
            sourceId = sourceId,
            sourcePackage = "com.android.messaging",
            title = "HDFCBK",
            text = text,
            postedAtEpochMs = fixedClock.millis()
        )
        repository.capture(input, parser.parseResult(input))
        return database.transactionInboxDao().observeActiveTransactions()
            .first()
            .first { row -> row.sourceAlertId == database.transactionInboxDao()
                .findAlertByFingerprint(com.ftracker.mobile.feature.transactions.domain.AlertFingerprint.create(
                    sourcePackage = input.sourcePackage,
                    notificationKey = input.sourceId,
                    title = input.title,
                    text = input.text
                ))!!.id
            }.id
    }
}
