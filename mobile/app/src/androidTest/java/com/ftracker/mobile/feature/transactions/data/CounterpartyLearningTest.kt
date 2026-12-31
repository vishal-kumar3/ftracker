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
import com.ftracker.mobile.feature.transactions.data.CounterpartyLearner
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import com.ftracker.mobile.feature.transactions.data.MergeUndo
import com.ftracker.mobile.feature.accounts.data.RoomAccountRepository
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.AccountIdentifierEntity
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyIdentifierEntity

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
    @Test
    fun factBackfillIsIdempotent(): Unit = runTest {
        capture("fact-backfill", "Rs.1357.00 debited from A/c XX2468 on 15-APR for UPI/412842-asha.test@okaxis.")
        database.transactionFactDao().deleteAll()
        val firstCount: Int = repository.backfillCaptureMetadata()
        val secondCount: Int = repository.backfillCaptureMetadata()
        assertEquals(1, firstCount)
        assertEquals(0, secondCount)
    }
    @Test
    fun mergeAndUndoMovesTransactionsAndIdentifiers(): Unit = runTest {
        val firstId: String = capture("merge-1", "Rs.1357.00 debited from A/c XX2468 on 15-APR for UPI/412843-asha.test@okaxis.")
        assertTrue(repository.editAndApprove(
            TransactionCandidateUpdate(
                transactionId = firstId,
                amountMinor = 135700L,
                merchantName = "Asha",
                type = TransactionType.DEBIT,
                channel = TransactionChannel.UPI,
                instrumentLastDigits = "2468",
                accountId = null,
                categoryId = "dining"
            )
        ))
        val fromId: String = database.transactionInboxDao().findTransactionById(firstId)!!.counterpartyId!!
        val intoId: String = "into-cp"
        database.counterpartyDao().insertCounterparty(
            CounterpartyEntity(intoId, "MERCHANT", "Asha Shop", null, null, 1L, 1L, null)
        )
        val learner: CounterpartyLearner = CounterpartyLearner(
            database.counterpartyDao(), database.transactionInboxDao(), database
        )
        val undo: MergeUndo? = learner.merge(fromId, intoId, fixedClock.millis())
        assertNotNull(undo)
        assertEquals(intoId, database.transactionInboxDao().findTransactionById(firstId)!!.counterpartyId)
        learner.undoMerge(undo!!, fixedClock.millis() + 1)
        assertEquals(fromId, database.transactionInboxDao().findTransactionById(firstId)!!.counterpartyId)
    }
    @Test
    fun mergeAndSplitKeepTheAutoApproveOptOut(): Unit = runTest {
        val dao = database.counterpartyDao()
        listOf("opted-out" to false, "target" to true).forEach { (id, isAllowed) ->
            dao.insertCounterparty(
                CounterpartyEntity(id, "MERCHANT", id, null, null, 1L, 1L, null, isAllowed)
            )
        }
        dao.insertIdentifier(
            CounterpartyIdentifierEntity("alias", "opted-out", "NAME_ALIAS", "opted out", "USER", 1.0, 1L, 1L, 1L, null)
        )
        val learner: CounterpartyLearner = CounterpartyLearner(dao, database.transactionInboxDao(), database = database)
        val undo: MergeUndo = learner.merge("opted-out", "target", 2L)!!
        assertFalse(dao.findCounterparty("target")!!.isAutoApproveAllowed)
        val splitId: String = learner.split("target", listOf("alias"), "Split name", 3L)!!
        assertFalse(dao.findCounterparty(splitId)!!.isAutoApproveAllowed)
        learner.undoMerge(undo, 4L)
        assertTrue(dao.findCounterparty("target")!!.isAutoApproveAllowed)
        assertFalse(dao.findCounterparty("opted-out")!!.isAutoApproveAllowed)
    }

    @Test
    fun ownAccountCannotBeMergedAway(): Unit = runTest {
        val accountId: String = "own-account"
        val learner: CounterpartyLearner = CounterpartyLearner(
            database.counterpartyDao(), database.transactionInboxDao(), database
        )
        val ownId: String = learner.ensureOwnAccount(
            com.ftracker.mobile.feature.accounts.data.local.AccountEntity(
                accountId, "HDFC ••2468", "BANK", "HDFC", "2468", "INR",
                null, null, null, null, false, true, 1L, 1L, null
            ),
            fixedClock.millis()
        )
        assertNull(learner.merge(ownId, "into-cp", fixedClock.millis()))
    }
    @Test
    fun forgetThenLearnRestoresIdentifierAndResolvesOriginal(): Unit = runTest {
        val transactionId: String = capture("forget-learn", "Rs.450.00 debited from A/c XX2468 on 15-APR for UPI/412844-asha.test@okaxis.")
        assertTrue(repository.editAndApprove(
            TransactionCandidateUpdate(
                transactionId = transactionId,
                amountMinor = 45000L,
                merchantName = "Asha Test",
                type = TransactionType.DEBIT,
                channel = TransactionChannel.UPI,
                instrumentLastDigits = "2468",
                accountId = null,
                categoryId = "dining"
            )
        ))
        val row = database.transactionInboxDao().findTransactionById(transactionId)!!
        val counterpartyId: String = row.counterpartyId!!
        val identifier: CounterpartyIdentifierEntity =
            database.counterpartyDao().listIdentifiers(counterpartyId).first()
        val learner: CounterpartyLearner = CounterpartyLearner(
            database.counterpartyDao(), database.transactionInboxDao(), database
        )
        assertEquals(1, learner.forget(identifier.id, fixedClock.millis()))
        assertNull(database.counterpartyDao().findByIdentifier(identifier.idType, identifier.normalizedValue))
        learner.learn(
            transactionId,
            "Asha Test",
            "dining",
            listOf(com.ftracker.mobile.core.transactions.IdentifierKey(identifier.idType, identifier.normalizedValue)),
            fixedClock.millis()
        )
        assertNotNull(database.counterpartyDao().findByIdentifier(identifier.idType, identifier.normalizedValue))
    }
    @Test
    fun aliasAddAndAssignRestoreDeletedIdentifier(): Unit = runTest {
        val accountRepository: RoomAccountRepository =
            RoomAccountRepository(database = database, clock = fixedClock)
        val account: AccountEntity = AccountEntity(
            "alias-account", "HDFC ••2468", "CREDIT_CARD", "HDFC", "2468", "INR",
            10000000L, null, null, null, false, true, 1L, 1L, null
        )
        database.accountDao().insertAccount(account)
        assertTrue(accountRepository.addIssuerAlias("alias-account", "HDFC", "2468"))
        val first: AccountIdentifierEntity =
            database.accountDao().findIdentifierAnyState("alias-account", "ISSUER_ALIAS", "HDFC:2468")!!
        assertTrue(database.accountDao().softDeleteIdentifier(first.id, fixedClock.millis()) > 0)
        assertTrue(accountRepository.addIssuerAlias("alias-account", "HDFC", "2468"))
        val restored: AccountIdentifierEntity =
            database.accountDao().findIdentifierAnyState("alias-account", "ISSUER_ALIAS", "HDFC:2468")!!
        assertNull(restored.deletedAtEpochMs)
    }
    @Test
    fun linkVpaFillsPastNameAndResolvesNextCapture(): Unit = runTest {
        val namedId: String = capture(
            "link-name",
            "Rs.1357.00 debited from A/c XX2468 on 15-APR for UPI/412850-SAMPLE SHOP."
        )
        assertTrue(repository.editAndApprove(
            TransactionCandidateUpdate(
                transactionId = namedId,
                amountMinor = 135_700L,
                merchantName = "SAMPLE SHOP",
                type = TransactionType.DEBIT,
                channel = TransactionChannel.UPI,
                instrumentLastDigits = "2468",
                accountId = null,
                categoryId = "shopping"
            )
        ))
        val counterpartyId: String = database.transactionInboxDao().findTransactionById(namedId)!!.counterpartyId!!
        val pastVpaId: String = capture(
            "link-vpa-past",
            "Rs.1357.00 debited from A/c XX2468 on 16-APR for UPI/412851-asha.test@okaxis."
        )
        val linked: Int = repository.linkVpa(counterpartyId, "asha.test@okaxis")
        val past = database.transactionInboxDao().findTransactionById(pastVpaId)!!
        assertTrue(linked > 0)
        assertEquals(counterpartyId, past.counterpartyId)
        assertEquals("SAMPLE SHOP", past.merchantName)
        val nextId: String = capture(
            "link-vpa-next",
            "Rs.1358.00 debited from A/c XX2468 on 17-APR for UPI/412852-asha.test@okaxis."
        )
        val next = database.transactionInboxDao().findTransactionById(nextId)!!
        assertEquals(counterpartyId, next.counterpartyId)
        assertEquals("SAMPLE SHOP", next.merchantName)
        assertEquals(
            counterpartyId,
            database.counterpartyDao().findByIdentifier("VPA", "asha.test@okaxis")!!.id
        )
    }
    @Test
    fun forgetThenRestoreIdentifierResolvesAgain(): Unit = runTest {
        val transactionId: String = capture(
            "forget-restore",
            "Rs.1357.00 debited from A/c XX2468 on 15-APR for UPI/412853-asha.test@okaxis."
        )
        assertTrue(repository.editAndApprove(
            TransactionCandidateUpdate(
                transactionId = transactionId,
                amountMinor = 135_700L,
                merchantName = "SAMPLE SHOP",
                type = TransactionType.DEBIT,
                channel = TransactionChannel.UPI,
                instrumentLastDigits = "2468",
                accountId = null,
                categoryId = "shopping"
            )
        ))
        val counterpartyId: String = database.transactionInboxDao().findTransactionById(transactionId)!!.counterpartyId!!
        val identifier: CounterpartyIdentifierEntity =
            database.counterpartyDao().listIdentifiers(counterpartyId).first { row -> row.idType == "VPA" }
        val learner: CounterpartyLearner = CounterpartyLearner(
            database.counterpartyDao(), database.transactionInboxDao(), database
        )
        assertEquals(1, learner.forget(identifier.id, fixedClock.millis()))
        assertNull(database.counterpartyDao().findByIdentifier("VPA", "asha.test@okaxis"))
        assertTrue(repository.restoreCounterpartyIdentifier(identifier.id))
        assertEquals(
            counterpartyId,
            database.counterpartyDao().findByIdentifier("VPA", "asha.test@okaxis")!!.id
        )
        val nextId: String = capture(
            "forget-restore-next",
            "Rs.1358.00 debited from A/c XX2468 on 18-APR for UPI/412854-asha.test@okaxis."
        )
        val next = database.transactionInboxDao().findTransactionById(nextId)!!
        assertEquals(counterpartyId, next.counterpartyId)
        assertEquals("SAMPLE SHOP", next.merchantName)
    }
    @Test
    fun splitMovesChosenIdentifiersToNewName(): Unit = runTest {
        val transactionId: String = capture(
            "split-1",
            "Rs.1357.00 debited from A/c XX2468 on 15-APR for UPI/412855-asha.test@okaxis."
        )
        assertTrue(repository.editAndApprove(
            TransactionCandidateUpdate(
                transactionId = transactionId,
                amountMinor = 135_700L,
                merchantName = "SAMPLE SHOP",
                type = TransactionType.DEBIT,
                channel = TransactionChannel.UPI,
                instrumentLastDigits = "2468",
                accountId = null,
                categoryId = "shopping"
            )
        ))
        val originalId: String = database.transactionInboxDao().findTransactionById(transactionId)!!.counterpartyId!!
        val identifiers: List<CounterpartyIdentifierEntity> =
            database.counterpartyDao().listIdentifiers(originalId)
        val vpaId: String = identifiers.first { row -> row.idType == "VPA" }.id
        val aliasId: String = identifiers.first { row -> row.idType == "NAME_ALIAS" }.id
        val splitId: String? = repository.splitCounterparty(originalId, listOf(vpaId), "Asha Test")
        assertNotNull(splitId)
        assertEquals("Asha Test", database.counterpartyDao().findCounterparty(splitId!!)!!.displayName)
        assertEquals(splitId, database.counterpartyDao().findByIdentifier("VPA", "asha.test@okaxis")!!.id)
        assertEquals(originalId, database.counterpartyDao().findByIdentifier("NAME_ALIAS", "sample shop")!!.id)
        assertEquals(listOf(aliasId), database.counterpartyDao().listIdentifiers(originalId).map { it.id })
        val splitNextId: String = capture(
            "split-next",
            "Rs.1358.00 debited from A/c XX2468 on 19-APR for UPI/412856-asha.test@okaxis."
        )
        val splitNext = database.transactionInboxDao().findTransactionById(splitNextId)!!
        assertEquals(splitId, splitNext.counterpartyId)
        assertEquals("Asha Test", splitNext.merchantName)
        val undo: Boolean = repository.undoSplitCounterparty(originalId, splitId, listOf(vpaId))
        assertTrue(undo)
        assertEquals(originalId, database.counterpartyDao().findByIdentifier("VPA", "asha.test@okaxis")!!.id)
        assertNotNull(database.counterpartyDao().findCounterparty(splitId))
        val emptySplitId: String? = repository.splitCounterparty(originalId, listOf(vpaId), "Asha Test")
        assertNotNull(emptySplitId)
        assertTrue(repository.undoSplitCounterparty(originalId, emptySplitId!!, listOf(vpaId)))
        assertNull(database.counterpartyDao().findCounterparty(emptySplitId))
        val restoredNextId: String = capture(
            "split-undo-next",
            "Rs.1359.00 debited from A/c XX2468 on 20-APR for UPI/412861-asha.test@okaxis."
        )
        val restoredNext = database.transactionInboxDao().findTransactionById(restoredNextId)!!
        assertEquals(originalId, restoredNext.counterpartyId)
        assertEquals("SAMPLE SHOP", restoredNext.merchantName)
    }
    @Test
    fun linkVpaFillsSeenAliasAndKeepsChosenMerchant(): Unit = runTest {
        database.counterpartyDao().insertCounterparty(
            CounterpartyEntity("cp-asha", "PERSON", "Asha Test", "dining", null, 1L, 1L, null)
        )
        val aliasPastId: String = capture(
            "link-alias-past",
            "Rs.1357.00 debited from A/c XX2468 on 16-APR for UPI/412857-asha.test@okaxis."
        )
        val aliasShortId: String = capture(
            "link-alias-short",
            "Rs.1358.00 debited from A/c XX2468 on 17-APR for UPI/412858-asha.test@okaxis."
        )
        val chosenId: String = capture(
            "link-alias-chosen",
            "Rs.1359.00 debited from A/c XX2468 on 18-APR for UPI/412859-asha.test@okaxis."
        )
        setMerchant(aliasPastId, "ASHA T asha")
        setMerchant(aliasShortId, "ASHA T")
        setMerchant(chosenId, "SAMPLE SHOP", reviewed = true)
        val linked: Int = repository.linkVpa("cp-asha", "asha.test@okaxis")
        val aliasPast = database.transactionInboxDao().findTransactionById(aliasPastId)!!
        val aliasShort = database.transactionInboxDao().findTransactionById(aliasShortId)!!
        val chosen = database.transactionInboxDao().findTransactionById(chosenId)!!
        assertTrue(linked > 0)
        assertEquals("cp-asha", aliasPast.counterpartyId)
        assertEquals("Asha Test", aliasPast.merchantName)
        assertEquals("Asha Test", aliasShort.merchantName)
        assertEquals("cp-asha", chosen.counterpartyId)
        assertEquals("SAMPLE SHOP", chosen.merchantName)
        assertEquals(
            "cp-asha",
            database.counterpartyDao().findByIdentifier("NAME_ALIAS", "asha t asha")!!.id
        )
        assertEquals(
            "cp-asha",
            database.counterpartyDao().findByIdentifier("NAME_ALIAS", "asha t")!!.id
        )
        val nextId: String = capture(
            "link-alias-next",
            "Rs.1360.00 debited from A/c XX2468 on 19-APR for UPI/412860-asha.test@okaxis."
        )
        val next = database.transactionInboxDao().findTransactionById(nextId)!!
        assertEquals("cp-asha", next.counterpartyId)
        assertEquals("Asha Test", next.merchantName)
    }
    @Test
    fun refundBillPaymentAndCreditDoNotProposeOwnTransfer(): Unit = runTest {
        val refundId: String = capture("proposal-refund", "Rs.450.00 refunded to A/c XX2468 from Test Shop on 15-Apr.")
        val billId: String = capture("proposal-bill", "Rs.450.00 bill payment from A/c XX2468 to Test Shop on 15-Apr.")
        val creditId: String = capture("proposal-credit", "Rs.450.00 credited to A/c XX2468 by Test Shop on 15-Apr.")
        for (id in listOf(refundId, billId, creditId)) {
            val row = database.transactionInboxDao().findTransactionById(id)!!
            assertNull(row.transferCounterpartyAccountId)
            assertFalse(row.type == "TRANSFER")
        }
    }
    @Test
    fun thisIsMeVpaTurnsPastAndFutureDebitsIntoTransfers(): Unit = runTest {
        val pastId: String = capture("me-1", "Rs.15000.00 debited from HDFC Bank A/c XX1234 on 12-07-26 towards demouser@okicici. UPI Ref 600000000301.")
        repository.approve(pastId)
        capture("me-acct", "Rs.10.00 debited from HDFC Bank A/c XX4321 on 12-07-26 towards Test Shop. UPI Ref 600000000300.")
        val target: String = approveAccount("4321")
        approveAccount("1234")
        assertEquals(1, repository.linkOwnVpa(target, "demouser@okicici", true))
        val past = database.transactionInboxDao().findTransactionById(pastId)!!
        assertEquals("TRANSFER", past.type)
        assertEquals(target, past.transferCounterpartyAccountId)
        val nextId: String = capture("me-2", "Rs.16000.00 debited from HDFC Bank A/c XX1234 on 12-07-26 towards demouser@okicici. UPI Ref 600000000304.")
        assertEquals(target, database.transactionInboxDao().findTransactionById(nextId)!!.transferCounterpartyAccountId)
    }
    @Test
    fun oppositeLegWithSameNameProposesLearnsAndForgetsOwnTransfer(): Unit = runTest {
        capture("pair-seed-1", "Rs.10.00 debited from HDFC Bank A/c XX1234 on 12-07-26 towards Test Shop. UPI Ref 600000000310.")
        capture("pair-seed-2", "Rs.11.00 debited from HDFC Bank A/c XX4321 on 12-07-26 towards Test Shop. UPI Ref 600000000311.")
        approveAccount("1234")
        val target: String = approveAccount("4321")
        val debitId: String = capture("pair-debit", "Rs.7000.00 debited from HDFC Bank A/c XX1234 on 12-07-26 towards DEMO USER. UPI Ref 600000000303.")
        capture("pair-credit", "Rs.7000.00 credited to your HDFC Bank A/c XX4321 on 12-07-26 from DEMO USER. UPI Ref 600000000399.")
        val proposed = database.transactionInboxDao().findTransactionById(debitId)!!
        assertEquals(target, proposed.transferCounterpartyAccountId)
        assertFalse(proposed.isReviewed)
        repository.approve(debitId)
        val nextId: String = capture("pair-next", "Rs.8000.00 debited from HDFC Bank A/c XX1234 on 12-07-26 towards DEMO USER. UPI Ref 600000000304.")
        val next = database.transactionInboxDao().findTransactionById(nextId)!!
        assertEquals(target, next.transferCounterpartyAccountId)
        repository.editAndApprove(
            TransactionCandidateUpdate(
                transactionId = nextId,
                amountMinor = 800_000L,
                merchantName = "DEMO USER",
                type = TransactionType.DEBIT,
                channel = TransactionChannel.UPI,
                instrumentLastDigits = "1234",
                accountId = next.accountId
            )
        )
        assertEquals("DEBIT", database.transactionInboxDao().findTransactionById(nextId)!!.type)
        val laterId: String = capture("pair-later", "Rs.9000.00 debited from HDFC Bank A/c XX1234 on 12-07-26 towards DEMO USER. UPI Ref 600000000305.")
        assertNull(database.transactionInboxDao().findTransactionById(laterId)!!.transferCounterpartyAccountId)
    }
    private suspend fun approveAccount(lastDigits: String): String {
        val account: AccountEntity = database.accountDao().listActiveAccounts().first { it.lastDigits == lastDigits }
        database.accountDao().markAccountApproved(id = account.id, updatedAt = fixedClock.millis())
        return account.id
    }
    private fun setMerchant(transactionId: String, merchantName: String, reviewed: Boolean = false): Unit {
        database.openHelper.writableDatabase.execSQL(
            "UPDATE transactions SET merchantName = ?, isReviewed = ? WHERE id = ?",
            arrayOf<Any>(merchantName, if (reviewed) 1 else 0, transactionId)
        )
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
