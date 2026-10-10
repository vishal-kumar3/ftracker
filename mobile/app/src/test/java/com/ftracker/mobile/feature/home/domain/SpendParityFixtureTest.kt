package com.ftracker.mobile.feature.home.domain

import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals

class SpendParityFixtureTest {
    @Test
    fun phoneMatchesSharedWebSpendFixture(): Unit {
        val fixtureFile: File = File("../../web/src/lib/analytics/spendParity.fixture.json")
        val fixture: Fixture = Json { ignoreUnknownKeys = true }
            .decodeFromString<Fixture>(fixtureFile.readText())
        val transactions: List<TransactionEntity> = fixture.rows.map { row ->
            TransactionEntity(
                id = row.id,
                sourceAlertId = "alert-${row.id}",
                sourceBankCode = row.sourceBankCode,
                type = row.type,
                amountMinor = row.amountMinor,
                currencyCode = row.currencyCode,
                channel = row.channel,
                instrumentType = row.instrumentType,
                instrumentLastDigits = row.instrumentLastDigits,
                merchantName = row.merchantName,
                reference = row.reference,
                availableBalanceMinor = null,
                confidence = 1.0,
                occurredAtEpochMs = row.occurredAtEpochMs,
                createdAtEpochMs = row.createdAtEpochMs,
                updatedAtEpochMs = row.updatedAtEpochMs,
                deletedAtEpochMs = row.deletedAtEpochMs,
                isReviewed = true,
                possibleDuplicateOfId = if (row.isPossibleDuplicate) "twin-${row.id}" else null,
                categoryId = row.categoryId,
                accountId = row.accountId,
                transferCounterpartyAccountId = null,
                tagsJson = TransactionTags.encode(row.tags)
            )
        }
        // p9 is synced as isPossibleDuplicate=false (approved). Model its earlier flagged state to prove the flip.
        val approvedP9: TransactionEntity = transactions.first { row -> row.id == "p9" }
        assertEquals(null, approvedP9.possibleDuplicateOfId)
        val flaggedTransactions: List<TransactionEntity> = transactions.map { row ->
            if (row.id == "p9") row.copy(possibleDuplicateOfId = "twin-p9") else row
        }
        val flaggedSpend: Long = spendMinor(flaggedTransactions, fixture)
        val approvedSpend: Long = spendMinor(transactions, fixture)
        assertEquals(fixture.expected.monthSpendMinor - fixture.expected.confirmedNewMinor, flaggedSpend)
        assertEquals(fixture.expected.monthSpendMinor, approvedSpend)
        assertEquals(fixture.expected.confirmedNewMinor, approvedSpend - flaggedSpend)
        assertEquals(fixture.expected.confirmedNewMinor, approvedP9.amountMinor)
        val summary: PeriodSpendSummary = summarize(transactions, fixture)
        assertEquals(fixture.expected.remainingMinor, summary.remainingMinor)
    }

    private fun spendMinor(transactions: List<TransactionEntity>, fixture: Fixture): Long {
        return summarize(transactions, fixture).spendMinor
    }

    private fun summarize(transactions: List<TransactionEntity>, fixture: Fixture): PeriodSpendSummary {
        return PeriodSpend.forCurrentMonth(
            transactions = transactions,
            accounts = emptyList(),
            statements = emptyList(),
            budgetTotalMinor = fixture.budgetMinor,
            nowEpochMs = fixture.nowEpochMs,
            zoneId = ZoneId.of("Asia/Kolkata")
        )
    }

    @Serializable
    private data class Fixture(
        val nowEpochMs: Long,
        val budgetMinor: Long,
        val rows: List<Row>,
        val expected: Expected
    )

    @Serializable
    private data class Row(
        val id: String,
        val sourceBankCode: String?,
        val type: String,
        val amountMinor: Long,
        val currencyCode: String,
        val channel: String,
        val instrumentType: String,
        val instrumentLastDigits: String?,
        val merchantName: String?,
        val reference: String?,
        val occurredAtEpochMs: Long,
        val createdAtEpochMs: Long,
        val updatedAtEpochMs: Long,
        val deletedAtEpochMs: Long?,
        val categoryId: String?,
        val accountId: String?,
        val isPossibleDuplicate: Boolean = false,
        val tags: List<String> = emptyList()
    )

    @Serializable
    private data class Expected(
        val monthSpendMinor: Long,
        val remainingMinor: Long,
        val excludedDuplicateCount: Int,
        val excludedDuplicateMinor: Long,
        val confirmedNewMinor: Long
    )
}
