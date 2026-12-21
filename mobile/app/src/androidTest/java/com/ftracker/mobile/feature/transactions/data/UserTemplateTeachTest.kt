package com.ftracker.mobile.feature.transactions.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.core.transactions.RegexTransactionParser
import com.ftracker.mobile.core.transactions.TeachSpan
import com.ftracker.mobile.core.transactions.TemplateSlot
import com.ftracker.mobile.core.transactions.TransactionAlertInput
import com.ftracker.mobile.core.transactions.TransactionParseResult
import com.ftracker.mobile.feature.transactions.data.local.UserAlertTemplateEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class UserTemplateTeachTest {
    private lateinit var database: FtrackerDatabase
    private lateinit var repository: RoomTransactionInboxRepository
    private val parser: RegexTransactionParser = RegexTransactionParser()
    private val clock: Clock = Clock.fixed(Instant.parse("2026-12-12T12:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp(): Unit {
        val context: Context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, FtrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = RoomTransactionInboxRepository(database = database, clock = clock)
    }

    @After
    fun tearDown(): Unit {
        database.close()
    }

    @Test
    fun teachThenRematchSiblingAndKeepInboxCandidate(): Unit = runTest {
        val first: TransactionAlertInput = teachInput(sourceId = "teach-a", text = TEACH_TEXT)
        val firstResult: TransactionParseResult = parser.parseResult(first)
        assertTrue(firstResult.isFinancialCandidate)
        assertEquals(null, firstResult.transaction)
        repository.capture(first, firstResult)
        val unmatched: TransactionInboxItem = repository.observeInbox().first().single()
        assertFalse(unmatched.hasParsedTransaction)
        val spans: List<TeachSpan> = teachSpans(firstResult.normalizedText)
        assertTrue(repository.teachUnmatchedAlert(unmatched.alertId, spans))
        val taught: TransactionInboxItem = repository.observeInbox().first().single { item ->
            item.alertId == unmatched.alertId
        }
        assertTrue(taught.hasParsedTransaction)
        assertFalse(taught.isReviewed)
        assertEquals(25000L, taught.amountMinor)
        assertEquals(0.60, taught.confidence)
        val stored: List<UserAlertTemplateEntity> = database.userAlertTemplateDao().listActive()
        assertEquals(1, stored.size)
        assertEquals("test bank", stored[0].sender)
        assertTrue(stored[0].template.contains("{AMOUNT}"))
        assertFalse(stored[0].template.contains("250.00"))
        assertFalse(stored[0].template.contains("asha.test@okaxis"))
        val sibling: TransactionAlertInput = teachInput(sourceId = "teach-b", text = SIBLING_TEXT)
        repository.capture(sibling, parser.parseResult(sibling))
        val siblingItem: TransactionInboxItem = repository.observeInbox().first().single { item ->
            item.title == "Test Bank" && item.amountMinor == 9950L
        }
        assertTrue(siblingItem.hasParsedTransaction)
        assertFalse(siblingItem.isReviewed)
        assertEquals("600000002469", siblingItem.reference)
        val other: TransactionAlertInput = teachInput(
            sourceId = "teach-c",
            title = "OTHERBK",
            text = TEACH_TEXT
        )
        repository.capture(other, parser.parseResult(other))
        val otherItem: TransactionInboxItem = repository.observeInbox().first().single { item ->
            item.title == "OTHERBK"
        }
        assertFalse(otherItem.hasParsedTransaction)
        val builtIn: TransactionAlertInput = TransactionAlertInput(
            sourceId = "hdfc-1",
            sourcePackage = "com.android.messaging",
            title = "HDFCBK",
            text = "Rs.123.45 debited from A/c XX1234 via UPI to SAMPLE SHOP. UPI Ref 600000000123.",
            postedAtEpochMs = 1_700_000_000_100L
        )
        val builtInResult: TransactionParseResult = parser.parseResult(builtIn)
        assertNotNull(builtInResult.transaction)
        repository.capture(builtIn, builtInResult)
        val hdfc: TransactionInboxItem = repository.observeInbox().first().single { item ->
            item.title == "HDFCBK"
        }
        assertTrue((hdfc.confidence ?: 0.0) > 0.60)
    }

    private fun teachInput(
        sourceId: String,
        text: String,
        title: String = "Test Bank"
    ): TransactionAlertInput {
        return TransactionAlertInput(
            sourceId = sourceId,
            sourcePackage = "com.android.messaging",
            title = title,
            text = text,
            postedAtEpochMs = 1_700_000_000_000L
        )
    }

    private fun teachSpans(normalized: String): List<TeachSpan> {
        return listOf(
            spanOf(normalized, "250.00", TemplateSlot.AMOUNT),
            spanOf(normalized, "debited", TemplateSlot.DIRECTION),
            spanOf(normalized, "XX2468", TemplateSlot.ACCOUNT),
            spanOf(normalized, "asha.test@okaxis", TemplateSlot.PAYEE),
            spanOf(normalized, "600000002468", TemplateSlot.REF)
        )
    }

    private fun spanOf(text: String, token: String, slot: TemplateSlot): TeachSpan {
        val start: Int = text.indexOf(token)
        return TeachSpan(start = start, end = start + token.length, slot = slot)
    }

    private companion object {
        const val TEACH_TEXT: String =
            "Mystery rail: Rs 250.00 debited for asha.test@okaxis. Mask XX2468. Date 12-12-26. Ref 600000002468"
        const val SIBLING_TEXT: String =
            "Mystery rail: Rs 99.50 debited for asha.test@okaxis. Mask XX2468. Date 13-12-26. Ref 600000002469"
    }
}
