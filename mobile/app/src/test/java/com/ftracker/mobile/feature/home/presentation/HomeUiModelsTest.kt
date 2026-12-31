package com.ftracker.mobile.feature.home.presentation

import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.ui.components.AmountTone
import com.ftracker.mobile.core.ui.components.TransactionKind
import com.ftracker.mobile.feature.home.domain.PeriodSpend
import com.ftracker.mobile.feature.home.domain.PeriodSpendComparison
import com.ftracker.mobile.feature.home.domain.PeriodSpendSummary
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.insights.domain.ComparisonBasis
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.insights.domain.SpendScope
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeUiModelsTest {
    @Test
    fun homeDeck_withoutAccountsKeepsMonthAndAddPages(): Unit {
        val pages: List<HomeDeckPage> = HomeUiModels.deckPages(emptyList())
        assertEquals(listOf(HomeDeckPageType.MONTH, HomeDeckPageType.ADD_ACCOUNT), pages.map { page -> page.type })
        assertEquals(0, HomeUiModels.initialDeckPageIndex(pages, null))
        assertEquals(0, HomeUiModels.initialDeckPageIndex(pages, "missing"))
    }

    @Test
    fun homeDeck_includesApprovedBankAndSkipsArchivedOrUnapprovedAccounts(): Unit {
        val pages: List<HomeDeckPage> = HomeUiModels.deckPages(
            listOf(
                HomeDeckAccount("bank", true, false),
                HomeDeckAccount("pending", false, false),
                HomeDeckAccount("archived", true, true),
                HomeDeckAccount("debit", true, false, "DEBIT_CARD")
            )
        )
        assertEquals(listOf("month", "account:bank", "add"), pages.map { page -> page.key })
        assertEquals(1, HomeUiModels.initialDeckPageIndex(pages, "bank"))
    }

    @Test
    fun homeDeck_selectsTheMostUrgentOverdueAccountWhenItHasAPage(): Unit {
        val pages: List<HomeDeckPage> = HomeUiModels.deckPages(
            listOf(HomeDeckAccount("overdue", true, false), HomeDeckAccount("later", true, false))
        )
        assertEquals(1, HomeUiModels.initialDeckPageIndex(pages, "overdue"))
    }

    @Test
    fun deckIndex_movesToNewlyAddedAccountFromAddPage(): Unit {
        val before: List<HomeDeckPage> = HomeUiModels.deckPages(listOf(HomeDeckAccount("old", true, false)))
        val after: List<HomeDeckPage> = HomeUiModels.deckPages(
            listOf(HomeDeckAccount("old", true, false), HomeDeckAccount("new", true, false))
        )
        val index: Int = HomeUiModels.deckIndexAfterPagesChange(
            pages = after,
            previousKeys = before.map { page -> page.key },
            selectedKey = "add",
            mostUrgentAccountId = null
        )
        assertEquals("account:new", after[index].key)
    }

    @Test
    fun deckIndex_keepsSelectedPageWhenNoAccountWasAdded(): Unit {
        val pages: List<HomeDeckPage> = HomeUiModels.deckPages(listOf(HomeDeckAccount("a", true, false)))
        val index: Int = HomeUiModels.deckIndexAfterPagesChange(
            pages = pages,
            previousKeys = pages.map { page -> page.key },
            selectedKey = "month",
            mostUrgentAccountId = "a"
        )
        assertEquals(0, index)
    }

    @Test
    fun pace_usesPeriodDaysAndHidesPerDayOnceClosed(): Unit {
        val open: HomeBudgetPace = HomeUiModels.pace(10_00L, 150_00L, 5, 15, true)
        assertEquals(50_00L, 150_00L * 5 / 15)
        assertEquals(5f / 15, open.paceFraction)
        assertEquals(10, open.daysLeft)
        assertEquals(14_00L, open.perDayMinor)
        val closed: HomeBudgetPace = HomeUiModels.pace(10_00L, 150_00L, 15, 15, false)
        assertNull(closed.perDayMinor)
        assertEquals(HomePaceStatus.ON_TRACK, closed.status)
    }

    @Test
    fun causeDeltaText_putsSignInResourceAndAbsoluteAmount(): Unit {
        assertEquals(CauseDeltaText(R.string.home_compare_cause_up, 1_200_00L), HomeUiModels.causeDeltaText(1_200_00L))
        assertEquals(CauseDeltaText(R.string.home_compare_cause_down, 1_200_00L), HomeUiModels.causeDeltaText(-1_200_00L))
        assertEquals(CauseDeltaText(R.string.home_compare_cause_up, 0L), HomeUiModels.causeDeltaText(0L))
    }

    @Test
    fun rollingWindowHeroIsClosedWithNoPerDay(): Unit {
        val today: LocalDate = LocalDate.of(2026, 10, 15)
        val rolling: SpendPeriod = SpendPeriod.RollingWindow(30, today.plusDays(1))
        val isOpen: Boolean = HomeUiModels.isHeroOpen(rolling, today)
        assertEquals(false, isOpen)
        val hero: HomeHeroModel = HomeUiModels.hero(
            summary(10_00L, PeriodSpendComparison.BUDGET, 100_00L), today, 30, 30, isOpen
        )!!
        assertEquals(false, hero.isOpen)
        assertNull(hero.budget!!.perDayMinor)
    }

    @Test
    fun closedMonthHeroHasNoPerDayAndOpenMonthStaysOpen(): Unit {
        val today: LocalDate = LocalDate.of(2026, 10, 15)
        val september: SpendPeriod = SpendPeriod.CalendarMonth(2026, 9)
        val isOpen: Boolean = HomeUiModels.isHeroOpen(september, today)
        assertEquals(false, isOpen)
        val hero: HomeHeroModel = HomeUiModels.hero(
            summary(10_00L, PeriodSpendComparison.BUDGET, 100_00L), today, 30, 30, isOpen
        )!!
        assertNull(hero.budget!!.perDayMinor)
        assertEquals(HomePaceStatus.ON_TRACK, hero.budget!!.status)
        assertTrue(HomeUiModels.isHeroOpen(SpendPeriod.CalendarMonth(2026, 10), today))
    }

    @Test
    fun hero_showsZeroInAnEmptyMonthAndHidesOnlyWithoutData(): Unit {
        val summary: PeriodSpendSummary = summary(spendMinor = 0L, comparison = PeriodSpendComparison.NONE, comparisonMinor = null)
        assertEquals(0L, HomeUiModels.hero(summary, LocalDate.of(2026, 10, 9))!!.amount.amountMinor)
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
    fun hero_usesIstDayAtMonthEdgeOnNonIstDevice(): Unit {
        val nowEpochMs: Long = ZonedDateTime.of(2026, 12, 1, 0, 30, 0, 0, SpendPeriod.IST).toInstant().toEpochMilli()
        val summary: PeriodSpendSummary = summary(spendMinor = 10_000L, comparison = PeriodSpendComparison.BUDGET, comparisonMinor = 4_500_000L)
        val saved: TimeZone = TimeZone.getDefault()
        try {
            for (zoneId: String in listOf("UTC", "America/Los_Angeles")) {
                TimeZone.setDefault(TimeZone.getTimeZone(zoneId))
                val today: LocalDate = SpendPeriod.istDate(nowEpochMs)
                assertEquals(1, today.dayOfMonth, zoneId)
                assertEquals(31, today.lengthOfMonth(), zoneId)
                val hero: HomeHeroModel = HomeUiModels.hero(summary, today)!!
                assertEquals(1, hero.dayOfMonth, zoneId)
                assertEquals(31, hero.daysInMonth, zoneId)
            }
        } finally {
            TimeZone.setDefault(saved)
        }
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
        assertEquals(TransactionKind.CREDIT, row(credit).kind)
        val transfer: TransactionInboxItem = item(type = TransactionType.TRANSFER, merchant = "Self")
        assertEquals(TransactionKind.TRANSFER, row(transfer).kind)
        val duplicate: TransactionInboxItem = item(type = TransactionType.DEBIT, merchant = "Cafe", isDuplicate = true)
        assertEquals(TransactionKind.DUPLICATE, row(duplicate, "Dining").kind)
        val blank: TransactionInboxItem = item(type = TransactionType.DEBIT, merchant = null, title = "")
        assertEquals("Spend", row(blank).title)
        val missing: TransactionInboxItem = item(type = TransactionType.DEBIT, merchant = "Cafe", amount = null)
        val missingRow = row(missing)
        assertTrue(missingRow.isAmountMissing)
        assertEquals("Unparsed amount", missingRow.caption)
    }

    @Test
    fun recentRow_repaymentWithoutMerchantUsesAccountThenKind(): Unit {
        val named: TransactionInboxItem = item(
            type = TransactionType.TRANSFER,
            merchant = null,
            title = "",
            accountName = "SBI ••••6402",
            tags = listOf("repayment")
        )
        assertEquals("SBI ••••6402", row(named).title)
        val bare: TransactionInboxItem = item(
            type = TransactionType.DEBIT,
            merchant = null,
            title = "",
            tags = listOf("bill_payment")
        )
        assertEquals("Card repayment", row(bare).title)
    }

    @Test
    fun recentRow_usesAccountNameAndLimitsCardRepayment(): Unit {
        val titled: TransactionInboxItem = item(
            type = TransactionType.DEBIT,
            merchant = null,
            title = "SBICARD",
            accountName = "SBI ••••6402"
        )
        assertEquals("SBI ••••6402", row(titled).title)
        val dashed: TransactionInboxItem = item(
            type = TransactionType.DEBIT,
            merchant = "—",
            title = "—",
            accountName = "—"
        )
        assertEquals("Spend", row(dashed).title)
        val bankTransfer: TransactionInboxItem = item(
            type = TransactionType.TRANSFER,
            merchant = null,
            title = "SBICARD",
            instrument = "ACCOUNT"
        )
        assertEquals("Spend", row(bankTransfer).title)
        val cardTransfer: TransactionInboxItem = item(
            type = TransactionType.TRANSFER,
            merchant = null,
            title = "",
            instrument = "CREDIT_CARD"
        )
        assertEquals("Card repayment", row(cardTransfer).title)
        val moneyIn: TransactionInboxItem = item(
            type = TransactionType.CREDIT,
            merchant = null,
            title = "NEFT"
        )
        assertEquals("Money in", row(moneyIn).title)
    }

    @Test
    fun recentRow_labelsAutoFiledSpends(): Unit {
        val filed: TransactionInboxItem = item(
            type = TransactionType.DEBIT,
            merchant = "SAMPLE SHOP",
            tags = listOf("auto_filed")
        )
        assertEquals("Dining · 9 Oct · Auto-filed", row(filed, category = "Dining").subtitle)
        val manual: TransactionInboxItem = item(
            type = TransactionType.DEBIT,
            merchant = "SAMPLE SHOP"
        )
        assertEquals("Dining · 9 Oct", row(manual, category = "Dining").subtitle)
    }

    private fun row(item: TransactionInboxItem, category: String? = null) = HomeUiModels.recentRow(
        item = item,
        categoryLabel = category,
        dateLabel = "9 Oct",
        cardRepaymentTitle = "Card repayment",
        moneyInTitle = "Money in",
        spendTitle = "Spend",
        unparsedAmountLabel = "Unparsed amount",
        autoFiledLabel = "Auto-filed"
    )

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
        amount: Long? = 100L,
        accountName: String? = null,
        tags: List<String> = emptyList(),
        instrument: String? = null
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
            instrumentType = instrument,
            instrumentLastDigits = "1234",
            merchantName = merchant,
            reference = null,
            confidence = 1.0,
            isReviewed = true,
            isPossibleDuplicate = isDuplicate,
            hasParsedTransaction = amount != null,
            accountDisplayName = accountName,
            tags = tags
        )
    }

    @Test
    fun closedEyebrow_rollingIsLabelOnly_calendarKeepsDays(): Unit {
        val rolling = SpendPeriod.RollingWindow(30, LocalDate.of(2026, 11, 29))
        assertTrue(HomeUiModels.closedEyebrowIsLabelOnly(rolling))
        assertTrue(!HomeUiModels.closedEyebrowIsLabelOnly(SpendPeriod.CalendarMonth(2026, 10)))
        assertTrue(!HomeUiModels.closedEyebrowIsLabelOnly(SpendPeriod.CustomRange(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 9))))
        assertTrue(!HomeUiModels.closedEyebrowIsLabelOnly(null))
    }

    @Test
    fun comparisonHeadlineLabel_sameDaysOnlyWhenPartial(): Unit {
        val fmt: (String) -> String = { "the same days of $it" }
        val oct = ComparisonBasis.Single(SpendPeriod.CalendarMonth(2026, 10))
        assertEquals("the same days of October", HomeUiModels.comparisonHeadlineLabel(oct, 15, "October", fmt))
        assertEquals("October", HomeUiModels.comparisonHeadlineLabel(oct, 31, "October", fmt))
        val feb = ComparisonBasis.Single(SpendPeriod.CalendarMonth(2026, 2))
        assertEquals("February", HomeUiModels.comparisonHeadlineLabel(feb, 28, "February", fmt))
        val rolling = ComparisonBasis.Single(SpendPeriod.RollingWindow(30, LocalDate.of(2026, 11, 29)))
        assertEquals("Last 30 days", HomeUiModels.comparisonHeadlineLabel(rolling, 10, "Last 30 days", fmt))
    }

    @Test
    fun onTrackChip_closedNeverUsesTodaysPace(): Unit {
        assertEquals(OnTrackChip.UNDER_TODAYS_PACE, HomeUiModels.onTrackChip(true))
        assertEquals(OnTrackChip.CLOSED_UNDER_BUDGET, HomeUiModels.onTrackChip(false))
        val today = LocalDate.of(2026, 11, 29)
        assertTrue(!HomeUiModels.isHeroOpen(SpendPeriod.RollingWindow(30, today), today))
        assertTrue(!HomeUiModels.isHeroOpen(SpendPeriod.CalendarMonth(2026, 10), today))
        assertTrue(HomeUiModels.isHeroOpen(SpendPeriod.CalendarMonth(2026, 11), today))
    }

    @Test
    fun currentCycleIsOpenAndLastCycleIsClosed(): Unit {
        val today: LocalDate = LocalDate.of(2026, 4, 2)
        val current: SpendPeriod = SpendPeriod.CardCycle(4, 2026, 4)
        val last: SpendPeriod = SpendPeriod.CardCycle(4, 2026, 3)
        assertTrue(HomeUiModels.isHeroOpen(current, today))
        assertTrue(!HomeUiModels.isHeroOpen(last, today))
        assertTrue(!HomeUiModels.closedEyebrowIsLabelOnly(last))
        assertEquals(OnTrackChip.UNDER_TODAYS_PACE, HomeUiModels.onTrackChip(true))
        assertEquals(OnTrackChip.CLOSED_UNDER_BUDGET, HomeUiModels.onTrackChip(false))
        val summary: PeriodSpendSummary = PeriodSpend.forPeriod(
            transactions = emptyList(),
            accounts = emptyList(),
            statements = emptyList(),
            spendMinor = 10_000L,
            monthlyBudgetMinor = 30_000L,
            period = current,
            label = "cycle"
        )
        assertEquals(31_000L, summary.comparisonMinor)
        assertEquals(31, summary.proratedDays)
        val open: HomeHeroModel? = HomeUiModels.hero(summary, today, elapsedDays = 29, totalDays = 31, isOpen = true)
        val closed: HomeHeroModel? = HomeUiModels.hero(summary, today, elapsedDays = 28, totalDays = 28, isOpen = false)
        assertTrue(open?.budget?.perDayMinor != null)
        assertNull(closed?.budget?.perDayMinor)
    }

    @Test
    fun availableLineSaysOnThisCardOnlyInAccountScope(): Unit {
        assertEquals(R.string.home_period_spend_vs_available_card, HomeUiModels.availableStringRes(SpendScope.Account("a")))
        assertEquals(R.string.home_period_spend_vs_available, HomeUiModels.availableStringRes(SpendScope.Combined))
    }
}
