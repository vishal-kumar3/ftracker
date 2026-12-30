package com.ftracker.mobile.feature.transactions.data

import com.ftracker.mobile.feature.transactions.domain.CsvExportOptions
import com.ftracker.mobile.feature.transactions.domain.CsvImportResult
import com.ftracker.mobile.feature.transactions.domain.ExportPrivacy
import com.ftracker.mobile.feature.transactions.domain.DeleteSyncUpdate
import com.ftracker.mobile.feature.transactions.domain.SyncMutationResult
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.core.transactions.NoiseReason
import com.ftracker.mobile.core.transactions.RegexTransactionParser
import com.ftracker.mobile.core.transactions.TransactionAlertInput
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.accounts.data.RoomAccountRepository
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.data.local.StatementSummaryEntity
import com.ftracker.mobile.feature.accounts.domain.CardMergeResult
import com.ftracker.mobile.feature.transactions.domain.ManualTransactionCreate
import com.ftracker.mobile.feature.transactions.domain.AlertFingerprint
import com.ftracker.mobile.feature.rules.domain.InMemoryMerchantRuleStore
import com.ftracker.mobile.feature.rules.domain.MerchantRuleRow
import com.ftracker.mobile.feature.home.domain.PeriodSpend
import com.ftracker.mobile.feature.transactions.data.local.CapturedAlertEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionInboxDao
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate
import com.ftracker.mobile.feature.transactions.domain.TransactionSyncItem
import com.ftracker.mobile.feature.transactions.domain.CaptureCounts
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.notifications.domain.InboxVisibleItems
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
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
import java.io.StringReader
import java.io.StringWriter
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class TransactionInboxDaoTest {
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
    fun captureDedupesIdenticalCallbacks(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "key-1",
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET. Avl Bal: Rs. 23,450.00"
        )
        val result = parser.parseResult(input)
        repository.capture(input, result)
        repository.capture(input, result)
        assertEquals(1, database.transactionInboxDao().countAlerts())
        assertEquals(1, database.transactionInboxDao().countActiveTransactions())
    }

    @Test
    fun captureCountsExcludeManualRowsAndOnlyCountActiveUnmatchedAsNotUnderstood(): Unit = runTest {
        val dao: TransactionInboxDao = database.transactionInboxDao()
        val dayStartEpochMs: Long = fixedClock.millis() - 86_400_000L
        suspend fun insertAlert(
            id: String,
            sourcePackage: String,
            firstSeenAtEpochMs: Long,
            hasParsedTransaction: Boolean,
            dismissedAtEpochMs: Long? = null
        ): Unit {
            dao.insertAlert(
                CapturedAlertEntity(
                    id = id,
                    fingerprint = "fingerprint-$id",
                    notificationKey = "key-$id",
                    sourcePackage = sourcePackage,
                    title = "Synthetic",
                    text = "Synthetic fixture",
                    normalizedText = "synthetic fixture",
                    postedAtEpochMs = firstSeenAtEpochMs,
                    firstSeenAtEpochMs = firstSeenAtEpochMs,
                    lastSeenAtEpochMs = firstSeenAtEpochMs,
                    parserVersion = 1,
                    hasParsedTransaction = hasParsedTransaction,
                    dismissedAtEpochMs = dismissedAtEpochMs
                )
            )
        }
        insertAlert("parsed", "bank.synthetic", dayStartEpochMs, true)
        insertAlert("unparsed", "bank.synthetic", dayStartEpochMs + 1L, false)
        insertAlert("dismissed", "bank.synthetic", dayStartEpochMs + 2L, false, dayStartEpochMs + 3L)
        insertAlert("older", "bank.synthetic", dayStartEpochMs - 1L, false)
        insertAlert("manual-parsed", "manual.entry", dayStartEpochMs, true)
        insertAlert("manual-unparsed", "manual.entry", dayStartEpochMs, false)
        val actual: CaptureCounts = repository.observeCaptureCounts(dayStartEpochMs).first()
        assertEquals(3, actual.readCount)
        assertEquals(1, actual.notUnderstoodCount)
    }

    @Test
    fun captureTreatsGmailRepostUnderNewKeyAsOneAlert(): Unit = runTest {
        val inputText: String = "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET."
        // 1 s apart and straddling a minute edge: still one alert.
        val first: TransactionAlertInput = createInput(
            sourceId = "gmail-key-a",
            sourcePackage = "com.google.android.gm",
            title = "HDFC Bank",
            text = inputText,
            postedAtEpochMs = 1_700_000_039_500L
        )
        val second: TransactionAlertInput = first.copy(sourceId = "gmail-key-b", postedAtEpochMs = 1_700_000_040_500L)
        repository.capture(first, parser.parseResult(first))
        repository.capture(second, parser.parseResult(second))
        assertEquals(1, database.transactionInboxDao().countAlerts())
        assertEquals(1, database.transactionInboxDao().countActiveTransactions())
    }

    @Test
    fun captureKeepsSameTextUnderNewKeyMinutesLaterButMergesSameKey(): Unit = runTest {
        val first: TransactionAlertInput = createInput(
            sourceId = "repeat-a",
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET.",
            postedAtEpochMs = 1_700_000_000_000L
        )
        val sameKeyLater: TransactionAlertInput = first.copy(postedAtEpochMs = 1_700_000_600_000L)
        val newKeyLater: TransactionAlertInput = first.copy(sourceId = "repeat-b", postedAtEpochMs = 1_700_000_600_000L)
        repository.capture(first, parser.parseResult(first))
        repository.capture(sameKeyLater, parser.parseResult(sameKeyLater))
        assertEquals(1, database.transactionInboxDao().countAlerts())
        repository.capture(newKeyLater, parser.parseResult(newKeyLater))
        assertEquals(2, database.transactionInboxDao().countAlerts())
    }

    @Test
    fun captureKeepsUnmatchedFinanceLikeAlert(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "key-2",
            title = "UNKNOWNBK",
            text = "Rs.250.00 debited for mystery rail XYZ-999."
        )
        repository.capture(input, parser.parseResult(input))
        val items: List<TransactionInboxItem> = repository.observeInbox().first()
        assertEquals(1, items.size)
        assertFalse(items[0].hasParsedTransaction)
        assertNull(items[0].transactionId)
        assertEquals(0, database.transactionInboxDao().countActiveTransactions())
    }

    @Test
    fun captureStoresOtpNoiseVerbatimButHidesAndExcludesItFromExport(): Unit = runTest {
        val dao: TransactionInboxDao = database.transactionInboxDao()
        val otpText: String = "482913 is your OTP for login. Do not share it with anyone."
        val first: TransactionAlertInput = createInput(
            sourceId = "noise-otp-a",
            title = "HDFCBK",
            text = otpText
        )
        val result = parser.parseResult(first)
        assertEquals(NoiseReason.OTP, result.noiseReason)
        repository.capture(first, result)
        val fingerprint: String = AlertFingerprint.create(
            sourcePackage = first.sourcePackage,
            notificationKey = first.sourceId,
            title = first.title,
            text = first.text
        )
        val stored: CapturedAlertEntity = dao.findAlertByFingerprint(fingerprint)!!
        assertEquals(RoomTransactionInboxRepository.NOISE_PARSER_VERSION, stored.parserVersion)
        assertTrue(stored.isNoise)
        assertEquals("OTP", stored.noiseReason)
        assertEquals(otpText, stored.text)
        assertNotNull(stored.dismissedAtEpochMs)
        assertTrue(repository.observeInbox().first().isEmpty())
        val repost: TransactionAlertInput = first.copy(
            sourceId = "noise-otp-b",
            postedAtEpochMs = first.postedAtEpochMs + 1_000L
        )
        val laterRepository: RoomTransactionInboxRepository = RoomTransactionInboxRepository(
            database = database,
            clock = Clock.fixed(fixedClock.instant().plusSeconds(1), ZoneOffset.UTC)
        )
        laterRepository.capture(repost, parser.parseResult(repost))
        val refreshed: CapturedAlertEntity = dao.findAlertByFingerprint(fingerprint)!!
        assertEquals(1, dao.countAlerts())
        assertEquals(fixedClock.millis() + 1_000L, refreshed.lastSeenAtEpochMs)
        assertEquals(0, dao.countActiveTransactions())
        val unmatched: TransactionAlertInput = createInput(
            sourceId = "noise-export-financial",
            title = "UNKNOWNBK",
            text = "Rs.250.00 debited for mystery rail XYZ-999."
        )
        repository.capture(unmatched, parser.parseResult(unmatched))
        val unmatchedAlertId: String = repository.observeInbox().first().single().alertId
        assertTrue(repository.dismiss(unmatchedAlertId))
        val writer: StringWriter = StringWriter()
        val rowCount: Int = repository.exportLedgerCsv(
            CsvExportOptions(includeUnmatchedAlerts = true),
            writer = writer
        )
        assertEquals(1, rowCount)
        assertTrue(writer.toString().contains("mystery rail XYZ-999"))
        assertFalse(writer.toString().contains("482913"))
        assertFalse(writer.toString().contains("OTP for login"))
    }

    @Test
    fun reparseMarksNoiseAndDoesNotReparseItAgain(): Unit = runTest {
        val dao: TransactionInboxDao = database.transactionInboxDao()
        val chatText: String = "Are we still meeting at 6 for dinner?"
        dao.insertAlert(
            CapturedAlertEntity(
                id = "legacy-noise",
                fingerprint = "legacy-noise-fingerprint",
                notificationKey = "legacy-noise-key",
                sourcePackage = "com.whatsapp",
                title = "Riya",
                text = chatText,
                normalizedText = "Riya $chatText",
                postedAtEpochMs = 1_700_000_000_000L,
                firstSeenAtEpochMs = 1_700_000_000_000L,
                lastSeenAtEpochMs = 1_700_000_000_000L,
                parserVersion = RoomTransactionInboxRepository.PARSER_VERSION,
                hasParsedTransaction = false
            )
        )
        assertEquals(1, repository.reparseUnmatchedAlerts())
        val stored: CapturedAlertEntity = dao.findAlertById("legacy-noise")!!
        assertEquals(RoomTransactionInboxRepository.NOISE_PARSER_VERSION, stored.parserVersion)
        assertTrue(stored.isNoise)
        assertNotNull(stored.noiseReason)
        assertNotNull(stored.dismissedAtEpochMs)
        assertTrue(repository.observeInbox().first().isEmpty())
        assertEquals(0, repository.reparseUnmatchedAlerts())
    }

    @Test
    fun reparseUnmatchedUpgradesPaymentsAndDismissesNoise(): Unit = runTest {
        val dao = database.transactionInboxDao()
        dao.insertAlert(
            CapturedAlertEntity(
                id = "noise-1",
                fingerprint = "noise-fp",
                notificationKey = "noise-key",
                sourcePackage = "com.google.android.gm",
                title = "Groww",
                text = "Report: Statement of Accounts of Funds",
                normalizedText = "Groww Report: Statement of Accounts of Funds",
                postedAtEpochMs = 1_700_000_000_000L,
                firstSeenAtEpochMs = 1_700_000_000_000L,
                lastSeenAtEpochMs = 1_700_000_000_000L,
                parserVersion = 1,
                hasParsedTransaction = false
            )
        )
        dao.insertAlert(
            CapturedAlertEntity(
                id = "repay-1",
                fingerprint = "repay-fp",
                notificationKey = "repay-key",
                sourcePackage = "com.google.android.apps.messaging",
                title = "AD-SLCBNK-T",
                text = "Repayment of Rs.1,567 received for the slice credit card. The amount has been credited to your card account - slice",
                normalizedText = "AD-SLCBNK-T Repayment of Rs.1,567 received for the slice credit card. The amount has been credited to your card account - slice",
                postedAtEpochMs = 1_700_000_000_100L,
                firstSeenAtEpochMs = 1_700_000_000_100L,
                lastSeenAtEpochMs = 1_700_000_000_100L,
                parserVersion = 1,
                hasParsedTransaction = false
            )
        )
        val changedCount: Int = repository.reparseUnmatchedAlerts()
        assertEquals(2, changedCount)
        val items: List<TransactionInboxItem> = repository.observeInbox().first()
        assertEquals(1, items.size)
        assertTrue(items[0].hasParsedTransaction)
        assertEquals(156700L, items[0].amountMinor)
        assertEquals(TransactionType.CREDIT, items[0].type)
        // No card digits: categorized as a repayment but left in Inbox (parser plan E).
        assertFalse(items[0].isReviewed)
        assertEquals("repayment", items[0].categoryId)
        assertFalse(items.any { item -> item.title == "Groww" })
    }

    @Test
    fun observeInboxEmitsPersistedRows(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "key-3",
            title = "AXISBK",
            text = "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400."
        )
        repository.capture(input, parser.parseResult(input))
        val items: List<TransactionInboxItem> = repository.observeInbox().first()
        assertEquals(1, items.size)
        assertEquals(12000L, items[0].amountMinor)
        assertEquals("OLA-CABS", items[0].merchantName)
        assertFalse(items[0].isReviewed)
    }

    @Test
    fun observeInboxMapsStoredVpaAndParseReasons(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "key-vpa",
            title = "HDFCBK",
            text = "Rs.1357.00 debited from A/c XX2468 on 15-APR to asha.test@okaxis Ref 412842."
        )
        repository.capture(input, parser.parseResult(input))
        val item: TransactionInboxItem = repository.observeInbox().first().single()
        assertEquals("asha.test@okaxis", item.payeeVpa)
        assertFalse(item.parseReasons.isNullOrBlank())
        assertNull(item.utr)
    }

    @Test
    fun captureFlagsExactReferenceDuplicate(): Unit = runTest {
        val first: TransactionAlertInput = createInput(
            sourceId = "key-4a",
            sourcePackage = "com.bank.a",
            title = "SBIBNK",
            text = "Rs.500 transferred through UPI Ref 412345678901 to ZOMATO.",
            postedAtEpochMs = 1_000L
        )
        val second: TransactionAlertInput = createInput(
            sourceId = "key-4b",
            sourcePackage = "com.bank.b",
            title = "SBIBNK",
            text = "Rs.500 transferred through UPI Ref 412345678901 to ZOMATO.",
            postedAtEpochMs = 2_000L
        )
        repository.capture(first, parser.parseResult(first))
        repository.capture(second, parser.parseResult(second))
        val items: List<TransactionInboxItem> = repository.observeInbox().first()
        assertEquals(2, items.size)
        assertTrue(items.any { item -> item.isPossibleDuplicate })
        val duplicate: TransactionInboxItem = items.first { item -> item.isPossibleDuplicate }
        assertEquals("412345678901", duplicate.reference)
        assertNull(duplicate.accountId)
        val firstTransactionId: String = items.first { item -> !item.isPossibleDuplicate }.transactionId!!
        assertTrue(repository.approve(firstTransactionId))
        assertTrue(repository.observeInbox().first().any { item -> item.isDuplicateOfReviewed })
    }

    @Test
    fun referenceDuplicateRequiresSameAmountAndNearbyDate(): Unit = runTest {
        val first: TransactionAlertInput = createInput(
            sourceId = "reference-bound-1",
            title = "SBIBNK",
            text = "Rs.500 transferred through UPI Ref 412345678901 to ZOMATO.",
            postedAtEpochMs = Instant.parse("2026-07-15T12:00:00Z").toEpochMilli()
        )
        val differentAmount: TransactionAlertInput = createInput(
            sourceId = "reference-bound-2",
            title = "SBIBNK",
            text = "Rs.600 transferred through UPI Ref 412345678901 to ZOMATO.",
            postedAtEpochMs = Instant.parse("2026-07-15T12:01:00Z").toEpochMilli()
        )
        val oldAmount: TransactionAlertInput = createInput(
            sourceId = "reference-bound-3",
            title = "SBIBNK",
            text = "Rs.500 transferred through UPI Ref 412345678901 to ZOMATO.",
            postedAtEpochMs = Instant.parse("2026-07-20T12:00:00Z").toEpochMilli()
        )
        repository.capture(first, parser.parseResult(first))
        repository.capture(differentAmount, parser.parseResult(differentAmount))
        repository.capture(oldAmount, parser.parseResult(oldAmount))
        assertFalse(repository.observeInbox().first().any { item ->
            item.amountMinor == 60_000L && item.isPossibleDuplicate
        })
        assertFalse(repository.observeInbox().first().any { item ->
            item.amountMinor == 50_000L &&
                item.occurredAtEpochMs == oldAmount.postedAtEpochMs &&
                item.isPossibleDuplicate
        })
    }

    @Test
    fun captureFlagsFuzzyDuplicateForSameAccountAndMerchant(): Unit = runTest {
        val first: TransactionAlertInput = createInput(
            sourceId = "key-5c",
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET.",
            postedAtEpochMs = 10_000L
        )
        val second: TransactionAlertInput = createInput(
            sourceId = "key-5d",
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/999999-BIGBASKET.",
            postedAtEpochMs = 20_000L
        )
        repository.capture(first, parser.parseResult(first))
        repository.capture(second, parser.parseResult(second))
        assertTrue(repository.observeInbox().first().any { item -> item.isPossibleDuplicate })
    }

    @Test
    fun captureWithoutDigitsDoesNotCreateAccount(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "no-digits",
            title = "GPay",
            text = "Paid ₹120 to OLA CABS using HDFC Bank"
        )
        repository.capture(input, parser.parseResult(input))
        val item: TransactionInboxItem = repository.observeInbox().first().single()
        assertEquals(null, item.accountId)
        assertTrue(database.accountDao().listActiveAccounts().isEmpty())
    }

    @Test
    fun approveCreditCardWithoutLimitPromptsUntilLimitIsSet(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "credit-card-no-limit",
            title = "ICICIBK",
            text = "Dear Customer, Your ICICI Bank Credit Card XX9264 has been used for a transaction of INR 1185.00 on Sep 18, 2026 at 01:46:33. Info: SWIGGY.",
            postedAtEpochMs = Instant.parse("2026-09-18T12:00:00Z").toEpochMilli()
        )
        repository.capture(input, parser.parseResult(input))
        val item: TransactionInboxItem = repository.observeInbox().first().single()
        val accountId: String = item.accountId!!
        assertEquals(accountId, repository.creditCardNeedingLimit(item.transactionId!!))
        assertTrue(repository.approve(item.transactionId))
        assertFalse(database.accountDao().findAccountById(accountId)!!.isApproved)
        assertFalse(repository.setCreditLimit(accountId, 0L))
        assertTrue(repository.setCreditLimit(accountId, 500_000L))
        val account = database.accountDao().findAccountById(accountId)!!
        assertTrue(account.isApproved)
        assertEquals(500_000L, account.creditLimitMinor)
    }

    @Test
    fun secondSpendOnLimitedCardDoesNotNeedAnotherLimit(): Unit = runTest {
        val firstId: String = captureSbiCard("sbi-limit-1", "600000000201", "70.00")
        val accountId: String = repository.observeInbox().first().single().accountId!!
        assertTrue(repository.setCreditLimit(accountId, 100_000_00L))
        assertTrue(repository.approve(firstId))
        val secondId: String = captureSbiCard("sbi-limit-2", "600000000202", "80.00")
        assertEquals(null, repository.creditCardNeedingLimit(secondId))
        val account = database.accountDao().findAccountById(accountId)!!
        assertTrue(account.isApproved)
        assertEquals(100_000_00L, account.creditLimitMinor)
        assertEquals(accountId, repository.observeInbox().first().single { item -> item.transactionId == secondId }.accountId)
    }

    @Test
    fun captureRevivesTombstonedCardAndKeepsItsLimit(): Unit = runTest {
        val firstId: String = captureSbiCard("sbi-revive-1", "600000000301", "70.00")
        val accountId: String = repository.observeInbox().first().single().accountId!!
        assertTrue(repository.setCreditLimit(accountId, 100_000_00L))
        assertTrue(repository.approve(firstId))
        assertTrue(database.accountDao().softDeleteAccount(accountId, 50_000L) > 0)
        val secondId: String = captureSbiCard("sbi-revive-2", "600000000302", "90.00")
        val linked: String = repository.observeInbox().first().single { item -> item.transactionId == secondId }.accountId!!
        assertEquals(accountId, linked)
        val revived = database.accountDao().findAccountById(accountId)!!
        assertEquals(null, revived.deletedAtEpochMs)
        assertEquals(100_000_00L, revived.creditLimitMinor)
        assertTrue(revived.isApproved)
    }

    @Test
    fun captureFlagsFuzzyAmountDuplicateWithinWindow(): Unit = runTest {
        val first: TransactionAlertInput = createInput(
            sourceId = "key-5a",
            sourcePackage = "com.bank.a",
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET. Avl Bal: Rs. 23,450.00",
            postedAtEpochMs = 10_000L
        )
        val second: TransactionAlertInput = createInput(
            sourceId = "key-5b",
            sourcePackage = "com.upi.app",
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX9999 on 15-APR for UPI/999999-BIGBASKET. Avl Bal: Rs. 1.00",
            postedAtEpochMs = 20_000L
        )
        repository.capture(first, parser.parseResult(first))
        repository.capture(second, parser.parseResult(second))
        val items: List<TransactionInboxItem> = repository.observeInbox().first()
        assertEquals(2, items.size)
        assertFalse(items.any { item -> item.isPossibleDuplicate })
    }

    @Test
    fun captureFlagsClosestSameAccountMerchantInsteadOfLatestCandidate(): Unit = runTest {
        val first: TransactionAlertInput = createInput(
            sourceId = "closest-1",
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1234 on 15-APR at 10:00:00 for UPI/111111-BIGBASKET.",
            postedAtEpochMs = Instant.parse("2026-07-15T12:00:00Z").toEpochMilli()
        )
        val latest: TransactionAlertInput = createInput(
            sourceId = "closest-2",
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1234 on 15-APR at 18:00:00 for UPI/222222-BIGBASKET.",
            postedAtEpochMs = Instant.parse("2026-07-15T12:00:00Z").toEpochMilli()
        )
        val closest: TransactionAlertInput = createInput(
            sourceId = "closest-3",
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1234 on 15-APR at 10:01:00 for UPI/333333-BIGBASKET.",
            postedAtEpochMs = Instant.parse("2026-07-15T12:00:00Z").toEpochMilli()
        )
        repository.capture(first, parser.parseResult(first))
        repository.capture(latest, parser.parseResult(latest))
        repository.capture(closest, parser.parseResult(closest))
        val items: List<TransactionInboxItem> = repository.observeInbox().first()
        val firstId: String = items.first { item -> item.title == "HDFCBK" && item.reference == "111111" }.transactionId!!
        val closestItem: TransactionInboxItem = items.first { item -> item.reference == "333333" }
        assertEquals(firstId, database.transactionInboxDao().findTransactionById(closestItem.transactionId!!)?.possibleDuplicateOfId)
    }

    @Test
    fun approveMarksReviewed(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "key-6",
            title = "AXISBK",
            text = "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400."
        )
        repository.capture(input, parser.parseResult(input))
        val transactionId: String? = repository.observeInbox().first().first().transactionId
        assertNotNull(transactionId)
        assertTrue(repository.approve(transactionId!!))
        val item: TransactionInboxItem = repository.observeInbox().first().first()
        assertTrue(item.isReviewed)
    }

    @Test
    fun approveClearsPossibleDuplicateAndCountsSpend(): Unit = runTest {
        val first: TransactionAlertInput = createInput(
            sourceId = "approve-twin-1",
            title = "HDFCBK",
            text = "Rs.500.00 debited from A/c XX1234 on 15-APR at 10:00:00 for UPI/444444-BIGBASKET.",
            postedAtEpochMs = Instant.parse("2026-07-15T12:00:00Z").toEpochMilli()
        )
        val second: TransactionAlertInput = createInput(
            sourceId = "approve-twin-2",
            title = "HDFCBK",
            text = "Rs.500.00 debited from A/c XX1234 on 15-APR at 10:01:00 for UPI/555555-BIGBASKET.",
            postedAtEpochMs = Instant.parse("2026-07-15T12:00:00Z").toEpochMilli()
        )
        repository.capture(first, parser.parseResult(first))
        repository.capture(second, parser.parseResult(second))
        val duplicate: TransactionInboxItem = repository.observeInbox().first().first { item -> item.reference == "555555" }
        assertTrue(repository.approve(duplicate.transactionId!!))
        val approved = database.transactionInboxDao().findTransactionById(duplicate.transactionId)
        assertNotNull(approved)
        assertTrue(approved!!.isReviewed)
        assertNull(approved.possibleDuplicateOfId)
        val synced = repository.listTransactionsForSync(
            cursor = com.ftracker.mobile.feature.transactions.domain.TransactionSyncCursor(),
            limit = 20
        ).items.first { item -> item.id == duplicate.transactionId }
        assertFalse(synced.isPossibleDuplicate)
        val summary = PeriodSpend.forCurrentMonth(
            transactions = listOf(approved),
            accounts = database.accountDao().listActiveAccounts(),
            statements = emptyList(),
            budgetTotalMinor = 100_000L,
            nowEpochMs = Instant.parse("2026-04-20T12:00:00Z").toEpochMilli(),
            zoneId = ZoneId.of("Asia/Kolkata")
        )
        assertEquals(50_000L, summary.spendMinor)
    }

    @Test
    fun approveThenUndoRestoresPossibleDuplicateLink(): Unit = runTest {
        val (firstId: String, secondId: String) = captureFuzzyTwins()
        assertEquals(firstId, database.transactionInboxDao().findTransactionById(secondId)!!.possibleDuplicateOfId)
        assertTrue(repository.approve(secondId))
        assertNull(database.transactionInboxDao().findTransactionById(secondId)!!.possibleDuplicateOfId)
        assertTrue(repository.unapprove(secondId))
        val restored = database.transactionInboxDao().findTransactionById(secondId)!!
        assertFalse(restored.isReviewed)
        assertEquals(firstId, restored.possibleDuplicateOfId)
    }

    @Test
    fun notDuplicateClearsFlagKeepsRowInInboxAndUndoRestoresIt(): Unit = runTest {
        val (firstId: String, secondId: String) = captureFuzzyTwins()
        val flagged: TransactionInboxItem = repository.observeInbox().first().first { item -> item.transactionId == secondId }
        assertEquals(firstId, repository.markNotDuplicate(secondId))
        val cleared = database.transactionInboxDao().findTransactionById(secondId)!!
        assertNull(cleared.possibleDuplicateOfId)
        assertFalse(cleared.isReviewed)
        assertNull(cleared.deletedAtEpochMs)
        assertFalse(repository.observeInbox().first().first { item -> item.transactionId == secondId }.isPossibleDuplicate)
        assertNull(repository.markNotDuplicate(secondId))
        assertTrue(repository.restorePossibleDuplicate(secondId, firstId))
        assertEquals(firstId, database.transactionInboxDao().findTransactionById(secondId)!!.possibleDuplicateOfId)
        assertEquals(flagged.duplicateOfAmountMinor, repository.observeInbox().first().first { item -> item.transactionId == secondId }.duplicateOfAmountMinor)
    }

    @Test
    fun sameAsDuplicateSoftDeletesOnlyThisRowAndUndoBringsItBack(): Unit = runTest {
        val (firstId: String, secondId: String) = captureFuzzyTwins()
        assertTrue(repository.reject(secondId))
        assertNotNull(database.transactionInboxDao().findTransactionById(secondId)!!.deletedAtEpochMs)
        assertNull(database.transactionInboxDao().findTransactionById(firstId)!!.deletedAtEpochMs)
        assertTrue(repository.observeInbox().first().none { item -> item.transactionId == secondId })
        assertTrue(repository.unreject(secondId))
        assertNull(database.transactionInboxDao().findTransactionById(secondId)!!.deletedAtEpochMs)
    }

    @Test
    fun undoSkipsCandidateThatAlreadyPointsBackAtThisRow(): Unit = runTest {
        val (firstId: String, secondId: String) = captureFuzzyTwins()
        assertTrue(repository.approve(firstId))
        assertTrue(repository.unapprove(firstId))
        val first = database.transactionInboxDao().findTransactionById(firstId)!!
        assertNull(first.possibleDuplicateOfId)
        assertEquals(firstId, database.transactionInboxDao().findTransactionById(secondId)!!.possibleDuplicateOfId)
    }

    @Test
    fun rejectingTwinClearsLinksAndInboxHint(): Unit = runTest {
        val (firstId: String, secondId: String) = captureFuzzyTwins()
        assertTrue(repository.approve(firstId))
        val hinted: TransactionInboxItem = repository.observeInbox().first().first { item -> item.transactionId == secondId }
        assertTrue(hinted.isPossibleDuplicate)
        assertTrue(hinted.isDuplicateOfReviewed)
        assertTrue(repository.reject(firstId))
        assertNull(database.transactionInboxDao().findTransactionById(secondId)!!.possibleDuplicateOfId)
        val cleared: TransactionInboxItem = repository.observeInbox().first().first { item -> item.transactionId == secondId }
        assertFalse(cleared.isPossibleDuplicate)
        assertFalse(cleared.isDuplicateOfReviewed)
    }

    @Test
    fun twinStateQueryTreatsDeletedTwinAsNoDuplicate(): Unit = runTest {
        val (firstId: String, secondId: String) = captureFuzzyTwins()
        assertEquals(listOf(secondId), database.transactionInboxDao().observeInboxTwinStates().first().map { state -> state.transactionId })
        // Sync soft-delete leaves the link in place; the query must still ignore the tombstoned twin.
        assertTrue(database.transactionInboxDao().softDeleteIfNewer(firstId, fixedClock.millis() + 1_000L) > 0)
        assertEquals(firstId, database.transactionInboxDao().findTransactionById(secondId)!!.possibleDuplicateOfId)
        assertTrue(database.transactionInboxDao().observeInboxTwinStates().first().isEmpty())
        assertFalse(repository.observeInbox().first().first { item -> item.transactionId == secondId }.isPossibleDuplicate)
    }

    @Test
    fun approveAppliesMatchingMerchantRule(): Unit = runTest {
        val ruleStore: InMemoryMerchantRuleStore = InMemoryMerchantRuleStore()
        ruleStore.replaceRules(
            listOf(
                MerchantRuleRow(
                    id = "rule-ola",
                    merchantContains = "ola",
                    categoryId = "transport",
                    updatedAtEpochMs = 1L
                )
            )
        )
        val inbox: RoomTransactionInboxRepository = RoomTransactionInboxRepository(
            database = database,
            clock = fixedClock,
            ruleStore = ruleStore
        )
        val input: TransactionAlertInput = createInput(
            sourceId = "key-rule-ola",
            title = "AXISBK",
            text = "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400."
        )
        inbox.capture(input, parser.parseResult(input))
        val transactionId: String? = inbox.observeInbox().first().first().transactionId
        assertNotNull(transactionId)
        assertTrue(inbox.approve(transactionId!!))
        assertEquals(
            "transport",
            database.transactionInboxDao().findTransactionById(transactionId)?.categoryId
        )
    }

    @Test
    fun editAndApprovePersistsCorrections(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "key-7",
            title = "AXISBK",
            text = "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400."
        )
        repository.capture(input, parser.parseResult(input))
        val transactionId: String? = repository.observeInbox().first().first().transactionId
        assertNotNull(transactionId)
        assertTrue(
            repository.editAndApprove(
                TransactionCandidateUpdate(
                    transactionId = transactionId!!,
                    amountMinor = 15000L,
                    merchantName = "OLA CABS EDITED",
                    type = TransactionType.DEBIT,
                    channel = TransactionChannel.UPI,
                    instrumentLastDigits = "4321",
                    accountId = null
                )
            )
        )
        val item: TransactionInboxItem = repository.observeInbox().first().first()
        assertTrue(item.isReviewed)
        assertEquals(15000L, item.amountMinor)
        assertEquals("OLA CABS EDITED", item.merchantName)
        assertEquals("4321", item.instrumentLastDigits)
    }

    @Test
    fun editAndApprovePersistsExplicitCategoryOverRule(): Unit = runTest {
        val ruleStore: InMemoryMerchantRuleStore = InMemoryMerchantRuleStore()
        ruleStore.replaceRules(
            listOf(
                MerchantRuleRow(
                    id = "rule-ola",
                    merchantContains = "ola",
                    categoryId = "transport",
                    updatedAtEpochMs = 1L
                )
            )
        )
        val inbox: RoomTransactionInboxRepository = RoomTransactionInboxRepository(
            database = database,
            clock = fixedClock,
            ruleStore = ruleStore
        )
        val input: TransactionAlertInput = createInput(
            sourceId = "key-edit-cat",
            title = "AXISBK",
            text = "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400."
        )
        inbox.capture(input, parser.parseResult(input))
        val transactionId: String? = inbox.observeInbox().first().first().transactionId
        assertNotNull(transactionId)
        assertTrue(
            inbox.editAndApprove(
                TransactionCandidateUpdate(
                    transactionId = transactionId!!,
                    amountMinor = 12000L,
                    merchantName = "OLA-CABS",
                    type = TransactionType.DEBIT,
                    channel = TransactionChannel.UPI,
                    instrumentLastDigits = "1234",
                    accountId = null,
                    categoryId = "dining"
                )
            )
        )
        assertEquals(
            "dining",
            database.transactionInboxDao().findTransactionById(transactionId)?.categoryId
        )
        assertEquals(
            "dining",
            inbox.observeInbox().first().first().categoryId
        )
    }

    @Test
    fun rejectTombsTransactionButKeepsAlertCount(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "key-8",
            title = "AXISBK",
            text = "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400."
        )
        repository.capture(input, parser.parseResult(input))
        val transactionId: String? = repository.observeInbox().first().first().transactionId
        assertNotNull(transactionId)
        assertTrue(repository.reject(transactionId!!))
        assertTrue(repository.observeInbox().first().isEmpty())
        assertEquals(1, database.transactionInboxDao().countAlerts())
        assertEquals(0, database.transactionInboxDao().countActiveTransactions())
    }

    @Test
    fun unapproveReturnsReviewedRowToInbox(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "undo-approve",
            title = "AXISBK",
            text = "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400."
        )
        repository.capture(input, parser.parseResult(input))
        val transactionId: String = repository.observeInbox().first().first().transactionId!!
        assertTrue(repository.approve(transactionId))
        assertTrue(repository.observeInbox().first().first().isReviewed)
        assertTrue(repository.unapprove(transactionId))
        val restored: TransactionInboxItem = repository.observeInbox().first().first()
        assertEquals(transactionId, restored.transactionId)
        assertFalse(restored.isReviewed)
    }

    @Test
    fun unrejectRestoresTombstoneAndAlert(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "undo-reject",
            title = "AXISBK",
            text = "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400."
        )
        repository.capture(input, parser.parseResult(input))
        val transactionId: String = repository.observeInbox().first().first().transactionId!!
        assertTrue(repository.reject(transactionId))
        assertTrue(repository.observeInbox().first().isEmpty())
        assertTrue(repository.unreject(transactionId))
        val restored: TransactionInboxItem = repository.observeInbox().first().first()
        assertEquals(transactionId, restored.transactionId)
        assertFalse(restored.isReviewed)
        assertEquals(1, database.transactionInboxDao().countActiveTransactions())
    }

    @Test
    fun undismissReturnsHiddenAlert(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "undo-dismiss",
            title = "UNKNOWNBK",
            text = "Rs.250.00 debited for mystery rail XYZ-999."
        )
        repository.capture(input, parser.parseResult(input))
        val alertId: String = repository.observeInbox().first().first().alertId
        assertTrue(repository.dismiss(alertId))
        assertTrue(repository.observeInbox().first().isEmpty())
        assertTrue(repository.undismiss(alertId))
        assertEquals(alertId, repository.observeInbox().first().first().alertId)
    }

    @Test
    fun exportLedgerCsvIncludesOnlyReviewedActiveTransactionsByDefault(): Unit = runTest {
        val approvedInput: TransactionAlertInput = createInput(
            sourceId = "export-approved",
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET. Avl Bal: Rs. 23,450.00",
            postedAtEpochMs = 1_700_000_010_000L
        )
        val pendingInput: TransactionAlertInput = createInput(
            sourceId = "export-pending",
            title = "AXISBK",
            text = "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400.",
            postedAtEpochMs = 1_700_000_020_000L
        )
        val rejectedInput: TransactionAlertInput = createInput(
            sourceId = "export-rejected",
            title = "SBIBNK",
            text = "Rs.500 transferred through UPI Ref 412345678901 to ZOMATO.",
            postedAtEpochMs = 1_700_000_030_000L
        )
        repository.capture(approvedInput, parser.parseResult(approvedInput))
        val approvedTransactionId: String = repository.observeInbox().first().first().transactionId!!
        repository.capture(pendingInput, parser.parseResult(pendingInput))
        repository.capture(rejectedInput, parser.parseResult(rejectedInput))
        val rejectedTransactionId: String = repository.observeInbox().first()
            .first { item -> item.title == "SBIBNK" }
            .transactionId!!
        repository.approve(approvedTransactionId)
        repository.reject(rejectedTransactionId)
        val writer = StringWriter()
        val rowCount: Int = repository.exportLedgerCsv(CsvExportOptions(includeUnmatchedAlerts = false), writer = writer)
        val csv: String = writer.toString()
        assertEquals(1, rowCount)
        assertTrue(csv.contains("BIGBASKET"))
        assertFalse(csv.contains("OLA-CABS"))
        assertFalse(csv.contains("ZOMATO"))
    }

    @Test
    fun ledgerDeleteThenRestoreBringsBackAReviewedRow(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "ledger-delete-restore",
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1357 on 15-APR for UPI/412839-TEST MERCHANT. Avl Bal: Rs. 23,450.00"
        )
        repository.capture(input, parser.parseResult(input))
        val transactionId: String = repository.observeInbox().first().first().transactionId!!
        repository.approve(transactionId)
        val deleted = repository.softDeleteIfNewer(DeleteSyncUpdate(transactionId, System.currentTimeMillis() + 1_000L))
        assertTrue(deleted is SyncMutationResult.Applied)
        assertNotNull(database.transactionInboxDao().findTransactionById(transactionId)?.deletedAtEpochMs)
        assertTrue(repository.restoreDeleted(transactionId))
        val restored = database.transactionInboxDao().findTransactionById(transactionId)!!
        assertNull(restored.deletedAtEpochMs)
        assertTrue(restored.isReviewed)
        assertFalse(repository.restoreDeleted(transactionId))
    }

    @Test
    fun exportLedgerCsvCanIncludePendingRowsAndMasksRawTextByDefault(): Unit = runTest {
        val pendingInput: TransactionAlertInput = createInput(
            sourceId = "export-pending-included",
            title = "AXISBK",
            text = "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400."
        )
        repository.capture(pendingInput, parser.parseResult(pendingInput))
        val masked = StringWriter()
        assertEquals(1, repository.exportLedgerCsv(CsvExportOptions(includePending = true), writer = masked))
        assertTrue(masked.toString().contains("OLA-CABS"))
        assertTrue(masked.toString().contains("Ref XXXXXX"))
        // The structured `reference` column keeps the parsed ref; only `raw_alert_text` is masked.
        assertFalse(masked.toString().contains("Ref 339400"))
        val full = StringWriter()
        repository.exportLedgerCsv(CsvExportOptions(includePending = true, showFullAlertText = true), writer = full)
        assertTrue(full.toString().contains("Ref 339400"))
        assertEquals(0, repository.exportLedgerCsv(CsvExportOptions(), writer = StringWriter()))
    }

    @Test
    fun exportLedgerCsvCanIncludeUnmatchedAlerts(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "export-unmatched",
            title = "UNKNOWNBK",
            text = "Rs.250.00 debited for mystery rail XYZ-999."
        )
        repository.capture(input, parser.parseResult(input))
        val writer = StringWriter()
        val rowCount: Int = repository.exportLedgerCsv(CsvExportOptions(includeUnmatchedAlerts = true), writer = writer)
        assertEquals(1, rowCount)
        assertTrue(writer.toString().contains("unmatched_alert"))
        assertTrue(writer.toString().contains("mystery rail XYZ-999"))
    }

    @Test
    fun importLedgerCsvRestoresExportedReviewedRowsIntoAnEmptyLedger(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "import-restore",
            title = "HDFCBK",
            text = "Rs.123.45 debited from A/c XX1234 on 15-APR for UPI/412839-SAMPLE SHOP. Avl Bal: Rs. 23,450.00"
        )
        repository.capture(input, parser.parseResult(input))
        val transactionId: String = repository.observeInbox().first().first().transactionId!!
        repository.approve(transactionId, categoryId = "groceries")
        val writer = StringWriter()
        repository.exportLedgerCsv(
            CsvExportOptions(privacy = ExportPrivacy.FULL, showFullAlertText = true),
            writer = writer
        )
        val restoredDatabase: FtrackerDatabase = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            FtrackerDatabase::class.java
        ).allowMainThreadQueries().build()
        try {
            val restored: RoomTransactionInboxRepository = RoomTransactionInboxRepository(
                database = restoredDatabase,
                clock = fixedClock
            )
            val result: CsvImportResult = restored.importLedgerCsv(StringReader(writer.toString()))
            assertEquals(1, result.insertedTransactions)
            assertEquals(0, result.skippedTransactions)
            val row = restoredDatabase.transactionInboxDao().findTransactionById(transactionId)
            assertNotNull(row)
            assertEquals(12345L, row!!.amountMinor)
            assertEquals("groceries", row.categoryId)
            assertTrue(row.isReviewed)
            val again: CsvImportResult = restored.importLedgerCsv(StringReader(writer.toString()))
            assertEquals(0, again.insertedTransactions)
            assertEquals(1, again.skippedTransactions)
        } finally {
            restoredDatabase.close()
        }
    }

    @Test
    fun importLedgerCsvRejectsUnknownHeaderAndLeavesRoomUnchanged(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "import-bad-header",
            title = "HDFCBK",
            text = "Rs.123.45 debited from A/c XX1234 on 15-APR for UPI/412839-SAMPLE SHOP. Avl Bal: Rs. 23,450.00"
        )
        repository.capture(input, parser.parseResult(input))
        val before: Int = database.transactionInboxDao().countActiveTransactions()
        var failed: Boolean = false
        try {
            repository.importLedgerCsv(StringReader("\"date\",\"amount\"\n\"2026-12-20\",\"123.45\"\n"))
        } catch (error: IllegalArgumentException) {
            failed = true
        }
        assertTrue(failed)
        assertEquals(before, database.transactionInboxDao().countActiveTransactions())
    }

    @Test
    fun inboxReviewShowsAccountGuessAndConfidence(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "acceptance-visible-fields",
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET. Avl Bal: Rs. 23,450.00"
        )
        repository.capture(input, parser.parseResult(input))
        val item: TransactionInboxItem = repository.observeInbox().first().first()
        assertEquals("BIGBASKET", item.merchantName)
        assertEquals(45000L, item.amountMinor)
        assertNotNull(item.accountId)
        assertEquals("HDFC ••••1234", item.accountDisplayName)
        assertNotNull(item.confidence)
        assertTrue(item.confidence!! > 0.0)
        assertFalse(item.isReviewed)
    }

    @Test
    fun failedReviewActionKeepsRawAlertVisible(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "acceptance-failed-action",
            title = "AXISBK",
            text = "INR 120 spent on UPI to OLA-CABS on 12-Jul. Ref 339400."
        )
        repository.capture(input, parser.parseResult(input))
        val before: TransactionInboxItem = repository.observeInbox().first().first()
        assertFalse(repository.approve("missing-transaction-id"))
        val after: TransactionInboxItem = repository.observeInbox().first().first()
        assertEquals(before.alertId, after.alertId)
        assertEquals("AXISBK", after.title)
        assertTrue(after.text.contains("OLA-CABS"))
        assertFalse(after.isReviewed)
    }

    @Test
    fun approveAutoApprovesLinkedAccount(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "approve-auto-card",
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET. Avl Bal: Rs. 23,450.00"
        )
        repository.capture(input, parser.parseResult(input))
        val item: TransactionInboxItem = repository.observeInbox().first().first()
        val accountId: String? = item.accountId
        assertNotNull(accountId)
        val before: AccountEntity? = database.accountDao().findAccountById(accountId!!)
        assertNotNull(before)
        assertFalse(before!!.isApproved)
        assertTrue(repository.approve(item.transactionId!!))
        val after: AccountEntity? = database.accountDao().findAccountById(accountId)
        assertNotNull(after)
        assertTrue(after!!.isApproved)
    }

    @Test
    fun approvingCreditCardWithoutLimitKeepsAccountPending(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "approve-credit-without-limit",
            title = "HDFCBK",
            text = "Rs.99.00 is debited from your HDFC Bank Credit Card ending 8888 towards TESTMERGE on 14 Jul, 2026 at 12:00:00."
        )
        repository.capture(input, parser.parseResult(input))
        val item: TransactionInboxItem = repository.observeInbox().first().single()
        val accountId: String = item.accountId!!
        assertTrue(repository.approve(item.transactionId!!))
        assertFalse(database.accountDao().findAccountById(accountId)!!.isApproved)
    }

    @Test
    fun rejectAccountHidesLinkedInboxTransactions(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "reject-card-cascade",
            title = "HDFCBK",
            text = "Rs.450.00 debited from A/c XX1234 on 15-APR for UPI/412839-BIGBASKET. Avl Bal: Rs. 23,450.00"
        )
        repository.capture(input, parser.parseResult(input))
        val accountId: String? = repository.observeInbox().first().first().accountId
        assertNotNull(accountId)
        RoomAccountRepository(database = database, clock = fixedClock).rejectAccount(accountId!!)
        assertTrue(repository.observeInbox().first().isEmpty())
        assertEquals(0, database.transactionInboxDao().countActiveTransactions())
        val account: AccountEntity? = database.accountDao().findAccountById(accountId)
        assertNotNull(account)
        assertNotNull(account!!.deletedAtEpochMs)
    }

    @Test
    fun captureAutoApprovesRefundWithCategoryAndTag(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "auto-refund",
            title = "HDFCBK",
            text = "Rs.499.00 has been refunded to your credit card XX1234 from AMAZON on 18-Jul-26."
        )
        repository.capture(input, parser.parseResult(input))
        val item: TransactionInboxItem = repository.observeInbox().first().first()
        assertTrue(item.isReviewed)
        assertEquals("refund", item.categoryId)
        val row = database.transactionInboxDao().findTransactionById(item.transactionId!!)
        assertNotNull(row)
        assertTrue(TransactionTags.decode(row!!.tagsJson).contains("refund"))
    }

    @Test
    fun captureRepaymentBumpsOpenStatementPaidMinor(): Unit = runTest {
        database.accountDao().insertAccount(
            AccountEntity(
                id = "acc-hdfc-0518",
                displayName = "HDFC ••••0518",
                kind = "CREDIT_CARD",
                bankCode = "HDFC",
                lastDigits = "0518",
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
        database.accountDao().insertStatement(
            CardStatementEntity(
                id = "st-pay",
                accountId = "acc-hdfc-0518",
                sourceAlertId = null,
                totalDueMinor = 10_000_00L,
                minimumDueMinor = 1_000_00L,
                dueDateEpochMs = fixedClock.millis() + 10L * 86_400_000L,
                statementDateEpochMs = null,
                paidMinor = 0L,
                status = "OPEN",
                createdAtEpochMs = 1L,
                updatedAtEpochMs = 1L,
                deletedAtEpochMs = null
            )
        )
        val input: TransactionAlertInput = createInput(
            sourceId = "auto-repay",
            title = "HDFCBK",
            text = "DEAR HDFCBANK CARDMEMBER, PAYMENT OF Rs. 5000.00 RECEIVED TOWARDS YOUR CREDIT CARD ENDING WITH 0518 ON 16-4-2025.YOUR AVAILABLE LIMIT IS RS. 420518"
        )
        repository.capture(input, parser.parseResult(input))
        val item: TransactionInboxItem = repository.observeInbox().first().first()
        assertTrue(item.isReviewed)
        assertEquals("bills", item.categoryId)
        val statement = database.accountDao().findOpenStatement("acc-hdfc-0518")
        assertNotNull(statement)
        assertEquals(5_000_00L, statement!!.paidMinor)
        assertEquals("PARTIAL", statement.status)
    }

    @Test
    fun captureRefundDoesNotBumpStatementPaidMinor(): Unit = runTest {
        database.accountDao().insertAccount(
            AccountEntity(
                id = "acc-hdfc-1234",
                displayName = "HDFC ••••1234",
                kind = "CREDIT_CARD",
                bankCode = "HDFC",
                lastDigits = "1234",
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
        database.accountDao().insertStatement(
            CardStatementEntity(
                id = "st-refund",
                accountId = "acc-hdfc-1234",
                sourceAlertId = null,
                totalDueMinor = 10_000_00L,
                minimumDueMinor = 1_000_00L,
                dueDateEpochMs = fixedClock.millis() + 10L * 86_400_000L,
                statementDateEpochMs = null,
                paidMinor = 0L,
                status = "OPEN",
                createdAtEpochMs = 1L,
                updatedAtEpochMs = 1L,
                deletedAtEpochMs = null
            )
        )
        val input: TransactionAlertInput = createInput(
            sourceId = "refund-no-paid",
            title = "HDFCBK",
            text = "Rs.499.00 has been refunded to your credit card XX1234 from AMAZON on 18-Jul-26."
        )
        repository.capture(input, parser.parseResult(input))
        val statement = database.accountDao().findOpenStatement("acc-hdfc-1234")
        assertNotNull(statement)
        assertEquals(0L, statement!!.paidMinor)
        assertEquals("OPEN", statement.status)
    }

    @Test
    fun createManualInsertsReviewedSpend(): Unit = runTest {
        val created = repository.createManual(
            com.ftracker.mobile.feature.transactions.domain.ManualTransactionCreate(
                amountMinor = 12_000L,
                merchantName = "Kirana",
                type = TransactionType.DEBIT,
                channel = TransactionChannel.UNKNOWN,
                instrumentLastDigits = null,
                accountId = null,
                categoryId = "groceries",
                note = null
            )
        )
        assertEquals(12_000L, created.amountMinor)
        assertEquals("Kirana", created.merchantName)
        assertEquals("groceries", created.categoryId)
        val row: TransactionEntity? = database.transactionInboxDao().findTransactionById(created.id)
        assertNotNull(row)
        assertTrue(row!!.isReviewed)
        assertEquals("Manual spend", database.transactionInboxDao().findAlertById(row.sourceAlertId)?.title)
        assertEquals(1, database.transactionInboxDao().countActiveTransactions())
        val inbox: List<TransactionInboxItem> = repository.observeInbox().first()
        assertEquals(1, inbox.size)
        assertTrue(inbox[0].isReviewed)
    }

    @Test
    fun manualCreditAndTransferUseEntryTitleAndKeepSpendFiltering(): Unit = runTest {
        val refund: TransactionSyncItem = repository.createManual(
            ManualTransactionCreate(
                amountMinor = 100_00L,
                merchantName = "Synthetic refund",
                type = TransactionType.CREDIT,
                channel = TransactionChannel.UNKNOWN,
                instrumentLastDigits = null,
                accountId = null,
                categoryId = "dining",
                note = null,
                tags = listOf("refund")
            )
        )
        val splitPayback: TransactionSyncItem = repository.createManual(
            ManualTransactionCreate(
                amountMinor = 200_00L,
                merchantName = "Synthetic payback",
                type = TransactionType.CREDIT,
                channel = TransactionChannel.UNKNOWN,
                instrumentLastDigits = null,
                accountId = null,
                categoryId = "dining",
                note = null,
                tags = listOf("split_payback")
            )
        )
        val income: TransactionSyncItem = repository.createManual(
            ManualTransactionCreate(
                amountMinor = 700_00L,
                merchantName = "Synthetic income",
                type = TransactionType.CREDIT,
                channel = TransactionChannel.UNKNOWN,
                instrumentLastDigits = null,
                accountId = null,
                categoryId = null,
                note = null
            )
        )
        val transfer: TransactionSyncItem = repository.createManual(
            ManualTransactionCreate(
                amountMinor = 300_00L,
                merchantName = "Synthetic transfer",
                type = TransactionType.TRANSFER,
                channel = TransactionChannel.UNKNOWN,
                instrumentLastDigits = null,
                accountId = null,
                categoryId = null,
                note = null,
                tags = listOf("own_transfer")
            )
        )
        for (created: TransactionSyncItem in listOf(refund, splitPayback, income, transfer)) {
            val row: TransactionEntity = database.transactionInboxDao().findTransactionById(created.id)!!
            assertEquals("Manual entry", database.transactionInboxDao().findAlertById(row.sourceAlertId)?.title)
        }
        val debit: TransactionSyncItem = repository.createManual(
            ManualTransactionCreate(
                amountMinor = 500_00L,
                merchantName = "Synthetic spend",
                type = TransactionType.DEBIT,
                channel = TransactionChannel.UNKNOWN,
                instrumentLastDigits = null,
                accountId = null,
                categoryId = "dining",
                note = null
            )
        )
        val rows: List<TransactionEntity> =
            listOf(refund, splitPayback, income, transfer, debit).map { created ->
                database.transactionInboxDao().findTransactionById(created.id)!!
            }
        val total: Long = PeriodSpend.forCurrentMonth(
            transactions = rows,
            accounts = emptyList(),
            statements = emptyList(),
            budgetTotalMinor = 0L,
            nowEpochMs = fixedClock.millis()
        ).spendMinor
        assertEquals(200_00L, total)
    }

    @Test
    fun captureStatementDismissesSourceAlert(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "stmt-dismiss",
            title = "HDFCBK",
            text = "Your statement for HDFC Bank Card ending XX1234 for Rs.45,000.00 is generated. Min amount due is Rs.4,500. Payment due date is 28 Mar 2026."
        )
        repository.capture(input, parser.parseResult(input))
        assertTrue(repository.observeInbox().first().isEmpty())
        val statements = database.accountDao().observeStatements().first()
        assertEquals(1, statements.size)
        assertEquals(45_000_00L, statements[0].totalDueMinor)
    }

    @Test
    fun captureDigitlessStatementLinksIssuersOnlyCard(): Unit = runTest {
        database.accountDao().insertAccount(createCreditCard(id = "acc-slice-1234", bankCode = "SLICE", lastDigits = "1234"))
        val input: TransactionAlertInput = createInput(
            sourceId = "stmt-digitless",
            title = "UPI app",
            sourcePackage = "com.example.upiapp",
            text = "Credit Card bill from SLICE Credit Card of ₹1,234.56 is now generated. Due in 15 days 2026-10-20"
        )
        repository.capture(input, parser.parseResult(input))
        val statements = database.accountDao().observeStatements().first()
        assertEquals(1, statements.size)
        assertEquals("acc-slice-1234", statements[0].accountId)
        assertTrue(repository.observeInbox().first().isEmpty())
    }

    @Test
    fun captureDigitlessStatementDroppedWhenIssuerCardIsAmbiguous(): Unit = runTest {
        database.accountDao().insertAccount(createCreditCard(id = "acc-slice-1234", bankCode = "SLICE", lastDigits = "1234"))
        database.accountDao().insertAccount(createCreditCard(id = "acc-slice-5678", bankCode = "SLICE", lastDigits = "5678"))
        val input: TransactionAlertInput = createInput(
            sourceId = "stmt-ambiguous",
            title = "UPI app",
            sourcePackage = "com.example.upiapp",
            text = "Credit Card bill from SLICE Credit Card of ₹1,234.56 is now generated. Due in 15 days 2026-10-20"
        )
        repository.capture(input, parser.parseResult(input))
        assertTrue(database.accountDao().observeStatements().first().isEmpty())
    }

    @Test
    fun captureRepostedStatementKeepsOneRow(): Unit = runTest {
        val texts: List<String> = listOf(
            "New smart statement for your HDFC Bank XXXX-1234. Bill amount: ₹12,345.67 Due date: November 9, 2026",
            "Chat forward: New smart statement for your HDFC Bank XXXX-1234. Bill amount: ₹12,345.67 Due date: November 9, 2026"
        )
        texts.forEachIndexed { index, text ->
            val input: TransactionAlertInput = createInput(
                sourceId = "stmt-repost-$index",
                title = "Bill app",
                sourcePackage = "com.example.billapp",
                text = text,
                postedAtEpochMs = 1_700_000_000_000L + index * 3_600_000L
            )
            repository.capture(input, parser.parseResult(input))
        }
        val statements = database.accountDao().observeStatements().first()
        assertEquals(1, statements.size)
        assertTrue(repository.observeInbox().first().isEmpty())
    }

    @Test
    fun captureDigitlessRepaymentLinksIssuersOnlyCard(): Unit = runTest {
        database.accountDao().insertAccount(createCreditCard(id = "acc-hdfc-1234", bankCode = "HDFC", lastDigits = "1234"))
        val input: TransactionAlertInput = createInput(
            sourceId = "repay-email",
            title = "HDFC Bank",
            sourcePackage = "com.google.android.gm",
            text = "We've received your repayment of ₹2,345.00 for the HDFC Bank credit card."
        )
        repository.capture(input, parser.parseResult(input))
        val rows = database.transactionInboxDao().observeActiveTransactions().first()
        assertEquals(1, rows.size)
        assertEquals("acc-hdfc-1234", rows[0].accountId)
        assertTrue(rows[0].isReviewed)
        assertEquals(listOf("repayment"), TransactionTags.decode(rows[0].tagsJson))
    }

    @Test
    fun captureDigitlessRepaymentWaitsInInboxWhenIssuerCardIsAmbiguous(): Unit = runTest {
        database.accountDao().insertAccount(createCreditCard(id = "acc-hdfc-1234", bankCode = "HDFC", lastDigits = "1234"))
        database.accountDao().insertAccount(createCreditCard(id = "acc-hdfc-5678", bankCode = "HDFC", lastDigits = "5678"))
        val input: TransactionAlertInput = createInput(
            sourceId = "repay-email-ambiguous",
            title = "HDFC Bank",
            sourcePackage = "com.google.android.gm",
            text = "We've received your repayment of ₹2,345.00 for the HDFC Bank credit card."
        )
        repository.capture(input, parser.parseResult(input))
        val rows = database.transactionInboxDao().observeActiveTransactions().first()
        assertEquals(1, rows.size)
        assertNull(rows[0].accountId)
        assertFalse(rows[0].isReviewed)
    }

    @Test
    fun captureBankSmsAndBillAppConfirmationKeepOneRepayment(): Unit = runTest {
        database.accountDao().insertAccount(createCreditCard(id = "acc-hdfc-1234", bankCode = "HDFC", lastDigits = "1234"))
        val postedAt: Long = Instant.parse("2026-11-05T06:00:00Z").toEpochMilli()
        val bankSms: TransactionAlertInput = createInput(
            sourceId = "repay-sms",
            title = "AX-HDFCBK-S",
            text = "Online Payment of Rs.4,500.00 vide Ref# AB12CD34EF56 was credited to your card ending 1234.",
            postedAtEpochMs = postedAt
        )
        val billApp: TransactionAlertInput = createInput(
            sourceId = "repay-bill-app",
            title = "Bill app",
            sourcePackage = "com.example.billapp",
            text = "Your HDFC Bank credit card payment was successful. Card: XXXX 1234. Amount paid: ₹4,500.00. UTR: 612345678901",
            postedAtEpochMs = postedAt + 2L * 60L * 60L * 1000L
        )
        repository.capture(bankSms, parser.parseResult(bankSms))
        repository.capture(billApp, parser.parseResult(billApp))
        val rows = database.transactionInboxDao().observeActiveTransactions().first()
        assertEquals(1, rows.size)
        assertEquals("AB12CD34EF56", rows[0].reference)
        assertEquals("acc-hdfc-1234", rows[0].accountId)
        assertTrue(InboxVisibleItems.from(repository.observeInbox().first()).isEmpty())
    }

    @Test
    fun captureStatementAppliesRepaymentMadeAfterItsStatementDate(): Unit = runTest {
        database.accountDao().insertAccount(createCreditCard(id = "acc-hdfc-1234", bankCode = "HDFC", lastDigits = "1234"))
        val repayment: TransactionAlertInput = createInput(
            sourceId = "repay-before-stmt-alert",
            title = "AX-HDFCBK-S",
            text = "Online Payment of Rs.4,500.00 vide Ref# AB12CD34EF56 was credited to your card ending 1234.",
            postedAtEpochMs = Instant.parse("2026-11-05T06:00:00Z").toEpochMilli()
        )
        repository.capture(repayment, parser.parseResult(repayment))
        listOf("stmt-late-0", "stmt-late-1").forEach { sourceId ->
            val statementAlert: TransactionAlertInput = createInput(
                sourceId = sourceId,
                title = "Bill app",
                sourcePackage = "com.example.billapp",
                text = "New smart statement for your HDFC Bank XXXX-1234. Bill amount: ₹12,345.67 Due date: November 9, 2026",
                postedAtEpochMs = Instant.parse("2026-11-03T06:00:00Z").toEpochMilli()
            )
            repository.capture(statementAlert, parser.parseResult(statementAlert))
        }
        val statements = database.accountDao().observeStatements().first()
        assertEquals(1, statements.size)
        assertEquals(4_500_00L, statements[0].paidMinor)
        assertEquals("PARTIAL", statements[0].status)
        assertEquals(1, database.accountDao().listStatementPaymentsForAccount("acc-hdfc-1234").size)
    }

    @Test
    fun undoRepaymentAndMarkPaidAgreeWithStatementLinks(): Unit = runTest {
        database.accountDao().insertAccount(createCreditCard(id = "acc-hdfc-1234", bankCode = "HDFC", lastDigits = "1234"))
        database.accountDao().insertStatement(
            CardStatementEntity(
                id = "st-links",
                accountId = "acc-hdfc-1234",
                sourceAlertId = null,
                totalDueMinor = 10_000_00L,
                minimumDueMinor = 1_000_00L,
                dueDateEpochMs = fixedClock.millis() + 10L * 86_400_000L,
                statementDateEpochMs = 1L,
                paidMinor = 0L,
                status = "OPEN",
                createdAtEpochMs = 1L,
                updatedAtEpochMs = 1L,
                deletedAtEpochMs = null
            )
        )
        val accounts: RoomAccountRepository = RoomAccountRepository(database = database, clock = fixedClock)
        val input: TransactionAlertInput = createInput(
            sourceId = "repay-undo",
            title = "AX-HDFCBK-S",
            text = "Online Payment of Rs.4,500.00 vide Ref# AB12CD34EF56 was credited to your card ending 1234."
        )
        repository.capture(input, parser.parseResult(input))
        val repaymentId: String = database.transactionInboxDao().observeActiveTransactions().first().single().id
        assertEquals(4_500_00L, database.accountDao().findStatementById("st-links")!!.paidMinor)
        accounts.markStatementPaid("st-links")
        assertTrue(repository.reject(repaymentId))
        assertEquals(10_000_00L, database.accountDao().findStatementById("st-links")!!.paidMinor)
        accounts.reopenStatement("st-links")
        assertEquals(0L, database.accountDao().findStatementById("st-links")!!.paidMinor)
        assertEquals("OPEN", database.accountDao().findStatementById("st-links")!!.status)
        assertTrue(repository.unreject(repaymentId))
        assertTrue(repository.approve(repaymentId, null))
        assertEquals(4_500_00L, database.accountDao().findStatementById("st-links")!!.paidMinor)
        assertEquals("PARTIAL", database.accountDao().findStatementById("st-links")!!.status)
        accounts.reopenStatement("st-links")
        assertEquals(0L, database.accountDao().findStatementById("st-links")!!.paidMinor)
        assertEquals("OPEN", database.accountDao().findStatementById("st-links")!!.status)
    }

    @Test
    fun captureCcBillpayIsReviewedBillPaymentDebit(): Unit = runTest {
        val input: TransactionAlertInput = createInput(
            sourceId = "cc-billpay",
            title = "Payment successful",
            sourcePackage = "com.example.bankapp",
            text = "Your payment of Rs.3,000.00 to HDFC CC BILLPAY was successful. Ref No 612345678901"
        )
        repository.capture(input, parser.parseResult(input))
        val rows = database.transactionInboxDao().observeActiveTransactions().first()
        assertEquals(1, rows.size)
        assertEquals("DEBIT", rows[0].type)
        assertEquals("612345678901", rows[0].reference)
        assertTrue(rows[0].isReviewed)
        assertEquals(listOf("bill_payment"), TransactionTags.decode(rows[0].tagsJson))
    }

    @Test
    fun impsCreditThenDebitAndAnotherConfirmationStayOneTransfer(): Unit = runTest {
        val dao = database.accountDao()
        dao.insertAccount(createCreditCard("from", "HDFC", "1234").copy(kind = "BANK"))
        dao.insertAccount(createCreditCard("to", "SBI", "5678").copy(kind = "BANK"))
        val debit = createInput("debit", "HDFCBK", "Rs.123.45 debited from A/c XX1234 via IMPS Ref# 600000000123.")
        val credit = createInput("credit", "SBIBNK", "Your a/c no. XX5678 is credited by Rs.123.45 - SAMPLE PAYEE (IMPS Ref# 600000000123)-SBI")
        for (input in listOf(credit, debit, debit.copy(sourceId = "repeat", text = debit.text + " Confirmed."))) {
            repository.capture(input, parser.parseResult(input))
        }
        val row = database.transactionInboxDao().observeActiveTransactions().first().single()
        assertEquals("TRANSFER", row.type)
        assertEquals("from", row.accountId)
        assertEquals("to", row.transferCounterpartyAccountId)
        assertFalse(row.isReviewed)
    }

    @Test
    fun mergePreservesHistoryAndTargetMetadata(): Unit = runTest {
        val dao = database.accountDao()
        dao.insertAccount(createCreditCard("old", "SBI", "1234").copy(isApproved = false))
        val target = createCreditCard("keep", "HDFC", "1234")
        dao.insertAccount(target)
        val created = repository.createManual(ManualTransactionCreate(12345L, "Sample shop", TransactionType.DEBIT,
            TransactionChannel.CARD, "1234", "old", null, null))
        dao.insertStatement(CardStatementEntity("bill", "old", null, 12345L, null, fixedClock.millis() + 1,
            null, 0, "OPEN", 1, 1, null))
        val accounts = RoomAccountRepository(database = database, clock = fixedClock)
        assertEquals(CardMergeResult.Merged, accounts.mergeCard("old", "keep"))
        assertEquals("keep", database.transactionInboxDao().findTransactionById(created.id)!!.accountId)
        assertEquals("keep", dao.findStatementById("bill")!!.accountId)
        assertEquals("keep", dao.findAccountById("old")!!.mergedIntoAccountId)
        assertEquals(listOf(target), dao.listActiveAccounts())
    }

    @Test
    fun conflictingStatementPeriodLeavesBothCardsAndTheirSummariesUntouched(): Unit = runTest {
        val dao = database.accountDao()
        val source = createCreditCard("old", "SBI", "1234").copy(isApproved = false)
        val target = createCreditCard("keep", "HDFC", "1234")
        val summary = StatementSummaryEntity("summary-a", source.id, "SBI", 1, 2, null, 12, null,
            null, null, null, null, 1, 1)
        dao.insertAccount(source)
        dao.insertAccount(target)
        dao.upsertStatementSummary(summary)
        val second = summary.copy(id = "summary-b", accountId = target.id, sourceBankCode = "HDFC", pointsEarned = 24)
        dao.upsertStatementSummary(second)
        val accounts = RoomAccountRepository(database = database, clock = fixedClock)
        assertEquals(CardMergeResult.Overlap(2), accounts.mergeCard(source.id, target.id))
        assertEquals(source, dao.findAccountById(source.id))
        assertEquals(target, dao.findAccountById(target.id))
        assertEquals(setOf(summary, second), dao.listStatementSummaries().toSet())
    }

    private fun createCreditCard(id: String, bankCode: String, lastDigits: String): AccountEntity {
        return AccountEntity(
            id = id,
            displayName = "$bankCode ••••$lastDigits",
            kind = "CREDIT_CARD",
            bankCode = bankCode,
            lastDigits = lastDigits,
            currencyCode = "INR",
            creditLimitMinor = 50_000_00L,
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

    private suspend fun captureFuzzyTwins(): Pair<String, String> {
        val first: TransactionAlertInput = createInput(
            sourceId = "twin-1",
            title = "HDFCBK",
            text = "Rs.500.00 debited from A/c XX1234 on 15-APR at 10:00:00 for UPI/444444-BIGBASKET.",
            postedAtEpochMs = Instant.parse("2026-07-15T12:00:00Z").toEpochMilli()
        )
        val second: TransactionAlertInput = createInput(
            sourceId = "twin-2",
            title = "HDFCBK",
            text = "Rs.500.00 debited from A/c XX1234 on 15-APR at 10:01:00 for UPI/555555-BIGBASKET.",
            postedAtEpochMs = Instant.parse("2026-07-15T12:00:00Z").toEpochMilli()
        )
        repository.capture(first, parser.parseResult(first))
        repository.capture(second, parser.parseResult(second))
        val items: List<TransactionInboxItem> = repository.observeInbox().first()
        val firstId: String = items.first { item -> item.reference == "444444" }.transactionId!!
        val secondId: String = items.first { item -> item.reference == "555555" }.transactionId!!
        return firstId to secondId
    }

    private suspend fun captureSbiCard(sourceId: String, reference: String, rupees: String): String {
        val input: TransactionAlertInput = createInput(
            sourceId = sourceId,
            title = "SBICARD",
            text = "Rs.$rupees spent on your SBI Credit Card ending with 6402 at SAMPLEMERCHANTSONAME on 12-07-26 via UPI (Ref No. $reference).",
            postedAtEpochMs = Instant.parse("2026-07-12T08:00:00Z").toEpochMilli()
        )
        repository.capture(input, parser.parseResult(input))
        return repository.observeInbox().first().first { item -> item.reference == reference }.transactionId!!
    }

    private fun createInput(
        sourceId: String,
        title: String,
        text: String,
        sourcePackage: String = "com.android.messaging",
        postedAtEpochMs: Long = 1_700_000_000_000L
    ): TransactionAlertInput {
        return TransactionAlertInput(
            sourceId = sourceId,
            sourcePackage = sourcePackage,
            title = title,
            text = text,
            postedAtEpochMs = postedAtEpochMs
        )
    }

    @Test
    fun removedCountIgnoresAlertsTheAppDismissedItself(): Unit = runTest {
        val userRemoved: MutableSet<String> = mutableSetOf()
        val inbox: RoomTransactionInboxRepository = RoomTransactionInboxRepository(
            database = database,
            clock = fixedClock,
            onUserRemoved = { ids: List<String> -> userRemoved.addAll(ids) },
            userRemovedIds = { userRemoved }
        )
        listOf("Rs.450.00 debited from A/c XX1234 on 15-APR.", "Rs.777.00 debited from A/c XX1234 on 16-APR.")
            .forEachIndexed { index: Int, text: String ->
                val input: TransactionAlertInput = createInput("removed-$index", "Synthetic Bank", text)
                inbox.capture(input, parser.parseResult(input))
            }
        val alertIds: List<String> = database.transactionInboxDao().listUndismissedAlertIds()
        assertEquals(2, alertIds.size)
        assertTrue(inbox.dismiss(alertIds[0]))
        database.transactionInboxDao().dismissAlert(alertIds[1], fixedClock.millis())
        assertEquals(1, inbox.observeRemovedCount(0L).first())
        assertTrue(inbox.undismiss(alertIds[0]))
        assertEquals(0, inbox.observeRemovedCount(0L).first())
    }
}
