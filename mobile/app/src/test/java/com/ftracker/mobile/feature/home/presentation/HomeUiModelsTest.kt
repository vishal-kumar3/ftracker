package com.ftracker.mobile.feature.home.presentation

import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.ui.components.AmountTone
import com.ftracker.mobile.core.ui.components.TransactionKind
import com.ftracker.mobile.feature.home.domain.PeriodSpendComparison
import com.ftracker.mobile.feature.home.domain.PeriodSpendSummary
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeUiModelsTest {
    @Test
    fun hero_hiddenWhenNoSpendAndNoComparison(): Unit {
        val summary: PeriodSpendSummary = summary(spendMinor = 0L, comparison = PeriodSpendComparison.NONE, comparisonMinor = null)
        assertNull(HomeUiModels.hero(summary, LocalDate.of(2026, 10, 9)))
        assertNull(HomeUiModels.hero(null, LocalDate.of(2026, 10, 9)))
    }

    @Test
    fun hero_passesPeriodSpendTotalThroughUnchanged(): Unit {
        val summary: PeriodSpendSummary = summary(spendMinor = 40_000L, comparison = PeriodSpendComparison.NONE, comparisonMinor = null)
        val hero: HomeHeroModel = HomeUiModels.hero(summary, LocalDate.of(2026, 10, 9))!!
        assertEquals(40_000L, hero.amount.amountMinor)
        assertEquals(AmountTone.ON_HERO, hero.amount.tone)
    }

    @Test
    fun pace_matchesFigmaOnTrackDay9(): Unit {
        val pace: HomeBudgetPace = HomeUiModels.pace(1_248_640L, 4_500_000L, LocalDate.of(2026, 10, 9))
        assertEquals(HomePaceStatus.ON_TRACK, pace.status)
        assertEquals(57_811L, pace.underPaceMinor)
        assertEquals(147_789L, pace.perDayMinor)
        assertEquals(22, pace.daysLeft)
    }

    @Test
    fun pace_aheadDay24(): Unit {
        val pace: HomeBudgetPace = HomeUiModels.pace(4_192_010L, 4_500_000L, LocalDate.of(2026, 10, 24))
        assertEquals(HomePaceStatus.AHEAD, pace.status)
        assertEquals(307_990L, pace.remainingMinor)
        assertEquals(7, pace.daysLeft)
    }

    @Test
    fun pace_overHidesPerDay(): Unit {
        val pace: HomeBudgetPace = HomeUiModels.pace(4_600_000L, 4_500_000L, LocalDate.of(2026, 10, 9))
        assertEquals(HomePaceStatus.OVER, pace.status)
        assertNull(pace.perDayMinor)
    }

    @Test
    fun recentRow_mapsCreditTransferDuplicateAndFallbackTitle(): Unit {
        val credit: TransactionInboxItem = item(type = TransactionType.CREDIT, merchant = "Salary")
        assertEquals(TransactionKind.CREDIT, HomeUiModels.recentRow(credit, null, "9 Oct", "—", "Unparsed amount").kind)
        val transfer: TransactionInboxItem = item(type = TransactionType.TRANSFER, merchant = "Self")
        assertEquals(TransactionKind.TRANSFER, HomeUiModels.recentRow(transfer, null, "9 Oct", "—", "Unparsed amount").kind)
        val duplicate: TransactionInboxItem = item(type = TransactionType.DEBIT, merchant = "Cafe", isDuplicate = true)
        assertEquals(TransactionKind.DUPLICATE, HomeUiModels.recentRow(duplicate, "Dining", "9 Oct", "—", "Unparsed amount").kind)
        val blank: TransactionInboxItem = item(type = TransactionType.DEBIT, merchant = null, title = "")
        assertEquals("—", HomeUiModels.recentRow(blank, null, "9 Oct", "—", "Unparsed amount").title)
        val missing: TransactionInboxItem = item(type = TransactionType.DEBIT, merchant = "Cafe", amount = null)
        val row = HomeUiModels.recentRow(missing, null, "9 Oct", "—", "Unparsed amount")
        assertTrue(row.isAmountMissing)
        assertEquals("Unparsed amount", row.caption)
    }

    private fun summary(spendMinor: Long, comparison: PeriodSpendComparison, comparisonMinor: Long?): PeriodSpendSummary {
        return PeriodSpendSummary(
            spendMinor = spendMinor,
            comparisonMinor = comparisonMinor,
            comparison = comparison,
            monthLabel = "October"
        )
    }

    private fun item(
        type: TransactionType,
        merchant: String?,
        title: String = merchant.orEmpty(),
        isDuplicate: Boolean = false,
        amount: Long? = 100L
    ): TransactionInboxItem {
        return TransactionInboxItem(
            alertId = "a",
            transactionId = "t",
            sourcePackage = "bank",
            title = title,
            text = "body",
            postedAtEpochMs = 0L,
            sourceBankCode = "AXIS",
            type = type,
            amountMinor = amount,
            currencyCode = "INR",
            channel = null,
            instrumentLastDigits = "1234",
            merchantName = merchant,
            reference = null,
            confidence = 1.0,
            isReviewed = true,
            isPossibleDuplicate = isDuplicate,
            hasParsedTransaction = amount != null
        )
    }
}
