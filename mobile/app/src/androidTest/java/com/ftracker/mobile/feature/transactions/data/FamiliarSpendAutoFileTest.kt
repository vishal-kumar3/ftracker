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
import com.ftracker.mobile.feature.rules.domain.InMemoryMerchantRuleStore
import com.ftracker.mobile.feature.rules.domain.MerchantRuleRow
import com.ftracker.mobile.feature.transactions.domain.FamiliarSpendAutoApprove
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class FamiliarSpendAutoFileTest {
    private lateinit var database: FtrackerDatabase
    private lateinit var repository: RoomTransactionInboxRepository
    private val parser: RegexTransactionParser = RegexTransactionParser()
    private val ruleStore: InMemoryMerchantRuleStore = InMemoryMerchantRuleStore()
    private val fixedClock: Clock = Clock.fixed(Instant.parse("2026-07-12T12:00:00Z"), ZoneOffset.UTC)
    private var autoFileEnabled: Boolean = true
    private val userApprovedIds: MutableList<String> = mutableListOf()

    @Before
    fun setUp(): Unit {
        val context: Context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, FtrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        autoFileEnabled = true
        repository = RoomTransactionInboxRepository(
            database = database,
            clock = fixedClock,
            ruleStore = ruleStore,
            isFamiliarAutoFileEnabled = { autoFileEnabled },
            onUserApproved = { id: String -> userApprovedIds.add(id) }
        )
    }

    @After
    fun tearDown(): Unit {
        database.close()
    }

    @Test
    fun secondCaptureAutoFilesWhenCounterpartyWasApprovedBefore(): Unit = runTest {
        approveDiningCafe("autofile-1", "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-ashe.test@okaxis.")
        val secondId: String = capture(
            "autofile-2",
            "Rs.451.00 debited from A/c XX1234 on 16-APR for UPI/412840-Test Cafe."
        )
        val row = database.transactionInboxDao().findTransactionById(secondId)!!
        assertTrue(row.isReviewed)
        assertEquals("dining", row.categoryId)
        assertTrue(TransactionTags.decode(row.tagsJson).contains(FamiliarSpendAutoApprove.AUTO_FILED_TAG))
        // Only the approval the user made counts towards "approved today".
        assertEquals(1, userApprovedIds.size)
        assertFalse(userApprovedIds.contains(secondId))
    }

    @Test
    fun ruleOnlyPathAutoFilesAfterPriorMatchingApproval(): Unit = runTest {
        ruleStore.replaceRules(
            listOf(
                MerchantRuleRow(
                    id = "rule-cafe",
                    merchantContains = "Sample Bistro",
                    categoryId = "dining",
                    updatedAtEpochMs = 1L
                )
            )
        )
        val firstId: String = capture(
            "rule-1",
            "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-Sample Bistro."
        )
        assertTrue(repository.approve(firstId, null))
        val first = database.transactionInboxDao().findTransactionById(firstId)!!
        assertEquals("dining", first.categoryId)
        assertEquals(
            1,
            database.transactionInboxDao().countReviewedDebitsMatchingMerchant("dining", "sample bistro")
        )
        val secondId: String = capture(
            "rule-2",
            "Rs.451.00 debited from A/c XX1234 on 16-APR for UPI/412840-Sample Bistro."
        )
        val second = database.transactionInboxDao().findTransactionById(secondId)!!
        assertTrue(second.isReviewed)
        assertEquals("dining", second.categoryId)
        assertTrue(TransactionTags.decode(second.tagsJson).contains(FamiliarSpendAutoApprove.AUTO_FILED_TAG))
    }

    @Test
    fun settingOffKeepsFamiliarSpendInInbox(): Unit = runTest {
        approveDiningCafe("off-1", "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-ashe.test@okaxis.")
        autoFileEnabled = false
        val secondId: String = capture(
            "off-2",
            "Rs.451.00 debited from A/c XX1234 on 16-APR for UPI/412840-Test Cafe."
        )
        val row = database.transactionInboxDao().findTransactionById(secondId)!!
        assertFalse(row.isReviewed)
        assertEquals("dining", row.categoryId)
    }

    @Test
    fun possibleDuplicateIsNeverAutoFiled(): Unit = runTest {
        approveDiningCafe("dup-1", "Rs.450.00 debited from A/c XX1234 on 15-APR at 10:00:00 for UPI/412839-Test Cafe.")
        val secondId: String = capture(
            "dup-2",
            "Rs.450.00 debited from A/c XX1234 on 15-APR at 10:01:00 for UPI/412840-Test Cafe."
        )
        val row = database.transactionInboxDao().findTransactionById(secondId)!!
        assertFalse(row.isReviewed)
        assertTrue(row.possibleDuplicateOfId != null)
    }

    @Test
    fun creditCardWithoutLimitStaysInInbox(): Unit = runTest {
        val firstId: String = capture(
            "cc-1",
            "Dear Customer, Your ICICI Bank Credit Card XX9264 has been used for a transaction of INR 1185.00 on Sep 18, 2026 at 01:46:33. Info: SAMPLE SHOP.",
            title = "ICICIBK",
            postedAtEpochMs = Instant.parse("2026-09-18T12:00:00Z").toEpochMilli()
        )
        repository.editAndApprove(
            TransactionCandidateUpdate(
                transactionId = firstId,
                amountMinor = 118_500L,
                merchantName = "SAMPLE SHOP",
                type = TransactionType.DEBIT,
                channel = TransactionChannel.CARD,
                instrumentLastDigits = "9264",
                accountId = database.transactionInboxDao().findTransactionById(firstId)!!.accountId,
                categoryId = "dining"
            )
        )
        val secondId: String = capture(
            "cc-2",
            "Dear Customer, Your ICICI Bank Credit Card XX9264 has been used for a transaction of INR 1186.00 on Sep 19, 2026 at 01:46:33. Info: SAMPLE SHOP.",
            title = "ICICIBK",
            postedAtEpochMs = Instant.parse("2026-09-19T12:00:00Z").toEpochMilli()
        )
        val row = database.transactionInboxDao().findTransactionById(secondId)!!
        assertFalse(row.isReviewed)
        val accountId: String = row.accountId!!
        assertEquals(
            1,
            database.transactionInboxDao().countReviewedDebitsForCounterpartyCategory(
                counterpartyId = row.counterpartyId ?: firstCounterpartyId(firstId),
                categoryId = "dining"
            )
        )
        assertTrue(database.accountDao().findAccountById(accountId)!!.creditLimitMinor == null)
    }

    private suspend fun firstCounterpartyId(transactionId: String): String {
        return database.transactionInboxDao().findTransactionById(transactionId)!!.counterpartyId!!
    }

    private suspend fun approveDiningCafe(sourceId: String, text: String): Unit {
        val firstId: String = capture(sourceId, text)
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
    }

    private suspend fun capture(
        sourceId: String,
        text: String,
        title: String = "HDFCBK",
        postedAtEpochMs: Long = fixedClock.millis()
    ): String {
        val input: TransactionAlertInput = TransactionAlertInput(
            sourceId = sourceId,
            sourcePackage = "com.android.messaging",
            title = title,
            text = text,
            postedAtEpochMs = postedAtEpochMs
        )
        repository.capture(input, parser.parseResult(input))
        return database.transactionInboxDao().observeActiveTransactions()
            .first()
            .first { row ->
                row.sourceAlertId == database.transactionInboxDao()
                    .findAlertByFingerprint(
                        com.ftracker.mobile.feature.transactions.domain.AlertFingerprint.create(
                            sourcePackage = input.sourcePackage,
                            notificationKey = input.sourceId,
                            title = input.title,
                            text = input.text
                        )
                    )!!.id
            }.id
    }
}
