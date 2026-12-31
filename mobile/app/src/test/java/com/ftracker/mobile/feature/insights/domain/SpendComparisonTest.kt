package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.home.domain.HomeLedgerItems
import com.ftracker.mobile.feature.home.domain.PeriodSpend
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpendComparisonTest {
    private val card: AccountEntity = account("card", "CREDIT_CARD")
    private val bank: AccountEntity = account("bank", "BANK_ACCOUNT")
    private val accounts: List<AccountEntity> = listOf(card, bank)

    @Test
    fun combinedVsSingleAccountAndCashCount(): Unit {
        val rows: List<TransactionEntity> = listOf(
            txn("a", 100_00L, ms(2026, 3, 5), accountId = "card"),
            txn("b", 50_00L, ms(2026, 3, 5), accountId = "bank"),
            txn("c", 25_00L, ms(2026, 3, 5), accountId = null),
            txn("d", 999_00L, ms(2026, 3, 5), accountId = "gone")
        )
        val s: Long = ms(2026, 3, 1)
        val e: Long = ms(2026, 4, 1)
        // Combined = every row SpendFilter keeps, like Home; the "gone" account row counts too.
        assertEquals(1_174_00L, SpendBreakdown.compute(rows, accounts, SpendScope.Combined, s, e).netMinor)
        assertEquals(100_00L, SpendBreakdown.compute(rows, accounts, SpendScope.Account("card"), s, e).netMinor)
        assertEquals(
            150_00L,
            SpendBreakdown.compute(rows, accounts, SpendScope.Selected(listOf("card", "bank")), s, e).netMinor
        )
    }

    @Test
    fun cardPurchaseCountedOnceAndBillPaymentIgnored(): Unit {
        val rows: List<TransactionEntity> = listOf(
            txn("p", 100_00L, ms(2026, 3, 5), accountId = "card"),
            txn("bill", 100_00L, ms(2026, 3, 20), accountId = "bank", tagsJson = """["bill_payment"]"""),
            txn("rep", 100_00L, ms(2026, 3, 20), accountId = "card", type = "CREDIT", tagsJson = """["repayment"]""")
        )
        val b: SpendBreakdown = SpendBreakdown.compute(
            rows, accounts, SpendScope.Combined, ms(2026, 3, 1), ms(2026, 4, 1)
        )
        assertEquals(100_00L, b.grossMinor)
        assertEquals(100_00L, b.netMinor)
    }

    @Test
    fun refundAndCashbackLowerNetNotGross(): Unit {
        val rows: List<TransactionEntity> = listOf(
            txn("p", 100_00L, ms(2026, 3, 5)),
            txn("r", 20_00L, ms(2026, 3, 6), type = "CREDIT", tagsJson = """["refund"]"""),
            txn("c", 5_00L, ms(2026, 3, 7), type = "CREDIT", tagsJson = """["cashback"]"""),
            txn("i", 500_00L, ms(2026, 3, 8), type = "CREDIT"),
            txn("u", 70_00L, ms(2026, 3, 8), isReviewed = false),
            txn("dup", 70_00L, ms(2026, 3, 8), dupOf = "p")
        )
        val b: SpendBreakdown = SpendBreakdown.compute(
            rows, accounts, SpendScope.Combined, ms(2026, 3, 1), ms(2026, 4, 1)
        )
        assertEquals(100_00L, b.grossMinor)
        assertEquals(20_00L, b.refundMinor)
        assertEquals(5_00L, b.cashbackMinor)
        assertEquals(75_00L, b.netMinor)
    }

    @Test
    fun sameDayToDateTruncatesComparison(): Unit {
        val rows: List<TransactionEntity> = listOf(
            txn("m1", 10_00L, ms(2026, 4, 3)),
            txn("m2", 30_00L, ms(2026, 4, 25)),
            txn("c1", 40_00L, ms(2026, 5, 2))
        )
        val r: SpendComparisonResult = SpendComparison.compare(
            rows, accounts, SpendScope.Combined,
            SpendPeriod.CalendarMonth(2026, 5),
            ComparisonBasis.Single(SpendPeriod.CalendarMonth(2026, 4)),
            nowEpochMs = ms(2026, 5, 10)
        )
        assertEquals(10, r.currentDays)
        assertEquals(10, r.comparisonDays)
        assertEquals(10_00L, r.comparison.netMinor)
        assertEquals(30_00L, r.deltaMinor)
        assertFalse(r.showPerDay)
        val full: SpendComparisonResult = SpendComparison.compare(
            rows, accounts, SpendScope.Combined,
            SpendPeriod.CalendarMonth(2026, 5),
            ComparisonBasis.Single(SpendPeriod.CalendarMonth(2026, 4)),
            nowEpochMs = ms(2026, 5, 10), sameDayToDate = false
        )
        assertEquals(40_00L, full.comparison.netMinor)
        assertEquals(30, full.comparisonDays)
        assertTrue(full.showPerDay)
    }

    @Test
    fun clampsWhenCurrentDayExceedsShorterPeriod(): Unit {
        val rows: List<TransactionEntity> = listOf(
            txn("f", 280_00L, ms(2026, 2, 28)),
            txn("m", 300_00L, ms(2026, 3, 29))
        )
        val r: SpendComparisonResult = SpendComparison.compare(
            rows, accounts, SpendScope.Combined,
            SpendPeriod.CalendarMonth(2026, 3),
            ComparisonBasis.Single(SpendPeriod.CalendarMonth(2026, 2)),
            nowEpochMs = ms(2026, 3, 30)
        )
        assertEquals(30, r.currentDays)
        assertEquals(28, r.comparisonDays)
        assertTrue(r.isClamped)
        assertTrue(r.showPerDay)
        assertEquals(280_00L, r.comparison.netMinor)
        assertEquals(10_00L, r.currentPerDayMinor)
        assertEquals(10_00L, r.comparisonPerDayMinor)
    }

    @Test
    fun febVsMarClosedMonthsShowDayCountsAndPerDay(): Unit {
        val rows: List<TransactionEntity> = listOf(
            txn("f", 280_00L, ms(2026, 2, 10)),
            txn("m", 310_00L, ms(2026, 3, 10))
        )
        val r: SpendComparisonResult = SpendComparison.compare(
            rows, accounts, SpendScope.Combined,
            SpendPeriod.CalendarMonth(2026, 3),
            ComparisonBasis.Single(SpendPeriod.CalendarMonth(2026, 2)),
            nowEpochMs = ms(2026, 6, 1)
        )
        assertEquals(31, r.currentDays)
        assertEquals(28, r.comparisonDays)
        assertFalse(r.isClamped)
        assertTrue(r.showPerDay)
        assertEquals(10_00L, r.currentPerDayMinor)
        assertEquals(10_00L, r.comparisonPerDayMinor)
        assertEquals(30_00L, r.deltaMinor)
    }

    @Test
    fun periodNavigation(): Unit {
        val mar = SpendPeriod.CalendarMonth(2026, 3)
        assertEquals(SpendPeriod.CalendarMonth(2026, 2), mar.previousEquivalent())
        assertEquals(SpendPeriod.CalendarMonth(2025, 3), mar.samePeriodLastYear())
        assertEquals(
            listOf(SpendPeriod.CalendarMonth(2026, 2), SpendPeriod.CalendarMonth(2026, 1), SpendPeriod.CalendarMonth(2025, 12)),
            mar.lastNEquivalentPeriods(3)
        )
        val range = SpendPeriod.CustomRange(LocalDate.of(2026, 3, 10), LocalDate.of(2026, 3, 20))
        assertEquals(
            SpendPeriod.CustomRange(LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 10)),
            range.previousEquivalent()
        )
        assertEquals(10, range.dayCount)
        assertEquals(ms(2026, 3, 10, 0), range.startEpochMs)
    }

    @Test
    fun threePeriodAverageAndSameLastYear(): Unit {
        val rows: List<TransactionEntity> = listOf(
            txn("j", 100_00L, ms(2026, 1, 5)),
            txn("f", 200_00L, ms(2026, 2, 5)),
            txn("d", 300_00L, ms(2025, 12, 5)),
            txn("n", 500_00L, ms(2026, 4, 5)),
            txn("ly", 90_00L, ms(2025, 4, 5))
        )
        val cur = SpendPeriod.CalendarMonth(2026, 4)
        val avg: SpendComparisonResult = SpendComparison.compare(
            rows, accounts, SpendScope.Combined, cur,
            ComparisonBasis.Average(cur.lastNEquivalentPeriods(3)),
            nowEpochMs = ms(2026, 6, 1)
        )
        // Mar(0), Feb(200), Jan(100) -> 100
        assertEquals(100_00L, avg.comparison.netMinor)
        val ly: SpendComparisonResult = SpendComparison.compare(
            rows, accounts, SpendScope.Combined, cur,
            ComparisonBasis.Single(cur.samePeriodLastYear()), nowEpochMs = ms(2026, 6, 1)
        )
        assertEquals(90_00L, ly.comparison.netMinor)
    }

    @Test
    fun rollingWindowEndsTodayAndPreviousIsAdjacent(): Unit {
        val now: Long = ms(2026, 3, 10)
        val w: SpendPeriod.RollingWindow = SpendPeriod.rollingEndingToday(7, now)
        assertEquals(LocalDate.of(2026, 3, 4), w.startDate)
        assertEquals(LocalDate.of(2026, 3, 11), w.endDateExclusive)
        assertEquals(LocalDate.of(2026, 2, 25), w.previousEquivalent().startDate)
        val rows: List<TransactionEntity> = listOf(
            txn("a", 70_00L, ms(2026, 3, 9)),
            txn("b", 14_00L, ms(2026, 3, 1))
        )
        val r: SpendComparisonResult = SpendComparison.compare(
            rows, accounts, SpendScope.Combined, w,
            ComparisonBasis.Single(w.previousEquivalent()), now
        )
        assertEquals(7, r.currentDays)
        assertEquals(70_00L, r.current.netMinor)
        assertEquals(14_00L, r.comparison.netMinor)
    }

    @Test
    fun topCausesOrderedByAbsoluteDeltaWithUnknownMerchant(): Unit {
        val rows: List<TransactionEntity> = listOf(
            txn("a", 500_00L, ms(2026, 3, 5), merchant = " QuickMart ", categoryId = "groceries"),
            txn("b", 100_00L, ms(2026, 3, 5), merchant = null, categoryId = "dining"),
            txn("c", 300_00L, ms(2026, 2, 5), merchant = "quickmart", categoryId = "groceries"),
            txn("d", 400_00L, ms(2026, 2, 5), merchant = "Gym", categoryId = "health"),
            txn("e", 10_00L, ms(2026, 3, 5), merchant = "Tea", categoryId = null),
            txn("f", 1_00L, ms(2026, 3, 5), merchant = "Pen", categoryId = "misc")
        )
        val r: SpendComparisonResult = SpendComparison.compare(
            rows, accounts, SpendScope.Combined,
            SpendPeriod.CalendarMonth(2026, 3),
            ComparisonBasis.Single(SpendPeriod.CalendarMonth(2026, 2)),
            nowEpochMs = ms(2026, 6, 1)
        )
        assertEquals(listOf("health", "groceries", "dining"), r.topCategoryCauses.map { it.key })
        assertEquals(listOf(-400_00L, 200_00L, 100_00L), r.topCategoryCauses.map { it.deltaMinor })
        assertEquals(listOf("gym", "quickmart", "unknown"), r.topMerchantCauses.map { it.key })
    }

    @Test
    fun emptyComparisonIsExplicitAndAllCurrentMerchantCausesRemainAvailable(): Unit {
        val rows: List<TransactionEntity> = listOf(
            txn("amazon", 180_000L, ms(2026, 12, 10), merchant = "Amazon"),
            txn("unknown", 70_000L, ms(2026, 12, 11), merchant = null),
            txn("bigbasket", 60_000L, ms(2026, 12, 12), merchant = "BigBasket"),
            txn("swiggy", 45_000L, ms(2026, 12, 13), merchant = "Swiggy")
        )
        val actual: SpendComparisonResult = SpendComparison.compare(
            rows = rows,
            accounts = accounts,
            scope = SpendScope.Combined,
            current = SpendPeriod.CalendarMonth(2026, 12),
            comparison = ComparisonBasis.Single(SpendPeriod.CalendarMonth(2026, 11)),
            nowEpochMs = ms(2027, 1, 1)
        )
        assertFalse(actual.comparisonHasData)
        assertEquals(listOf("amazon", "unknown", "bigbasket"), actual.topMerchantCauses.map { cause -> cause.key })
        assertEquals(listOf("amazon", "unknown", "bigbasket", "swiggy"), actual.allMerchantCauses.map { cause -> cause.key })
    }

    @Test
    fun combinedMatchesHomePeriodSpend(): Unit {
        val pending: AccountEntity = account("pending", "CREDIT_CARD", isApproved = false)
        val archived: AccountEntity = account("old", "BANK_ACCOUNT", isArchived = true)
        val all: List<AccountEntity> = listOf(card, bank, pending, archived)
        val rows: List<TransactionEntity> = listOf(
            txn("c", 100_00L, ms(2026, 3, 5), accountId = "card"),
            txn("p", 200_00L, ms(2026, 3, 6), accountId = "pending"),
            txn("o", 300_00L, ms(2026, 3, 7), accountId = "old"),
            txn("cash", 50_00L, ms(2026, 3, 8), accountId = null),
            txn("r", 20_00L, ms(2026, 3, 9), type = "CREDIT", accountId = "card", tagsJson = """["refund"]"""),
            txn("bill", 400_00L, ms(2026, 3, 10), accountId = "bank", tagsJson = """["bill_payment"]""")
        )
        val now: Long = ms(2026, 3, 15)
        val month: SpendPeriod.CalendarMonth = SpendPeriod.currentMonth(now)
        val combined: Long = SpendBreakdown.compute(
            rows, all, SpendScope.Combined, month.startEpochMs, month.endEpochMs
        ).netMinor
        val home: Long = PeriodSpend.forCurrentMonth(rows, all, emptyList(), 0L, now, SpendPeriod.IST).spendMinor
        assertEquals(630_00L, combined)
        assertEquals(home, combined)
    }

    @Test
    fun rejectsEmptyOrReversedPeriods(): Unit {
        val d: LocalDate = LocalDate.of(2026, 3, 10)
        assertFailsWith<IllegalArgumentException> { SpendPeriod.CustomRange(d.plusDays(10), d) }
        assertFailsWith<IllegalArgumentException> { SpendPeriod.CustomRange(d, d) }
        assertFailsWith<IllegalArgumentException> { SpendPeriod.RollingWindow(0, d) }
        assertFailsWith<IllegalArgumentException> { SpendPeriod.RollingWindow(-7, d) }
    }

    @Test
    fun refundAndCashbackAreNotCategoryCauses(): Unit {
        val rows: List<TransactionEntity> = listOf(
            txn("d", 100_00L, ms(2026, 3, 5), merchant = "Cafe", categoryId = "dining"),
            txn("r", 40_00L, ms(2026, 3, 6), type = "CREDIT", merchant = "Cafe",
                categoryId = "refund", tagsJson = """["refund"]"""),
            txn("cb", 5_00L, ms(2026, 3, 7), type = "CREDIT", merchant = "Bank",
                categoryId = "cashback", tagsJson = """["cashback"]""")
        )
        val r: SpendComparisonResult = SpendComparison.compare(
            rows, accounts, SpendScope.Combined,
            SpendPeriod.CalendarMonth(2026, 3),
            ComparisonBasis.Single(SpendPeriod.CalendarMonth(2026, 2)),
            nowEpochMs = ms(2026, 6, 1)
        )
        assertEquals(listOf("dining"), r.topCategoryCauses.map { it.key })
        assertEquals(55_00L, r.current.netMinor)
        assertEquals(60_00L, r.current.byMerchant["cafe"]) // merchant netting kept
    }

    @Test
    fun istMonthEdgeRows(): Unit {
        val mar = SpendPeriod.CalendarMonth(2026, 3)
        val apr = SpendPeriod.CalendarMonth(2026, 4)
        val rows: List<TransactionEntity> = listOf(
            txn("late", 10_00L, istMs(2026, 3, 31, 23, 59)),
            txn("next", 20_00L, istMs(2026, 4, 1, 0, 0))
        )
        assertEquals(10_00L, SpendBreakdown.compute(rows, accounts, SpendScope.Combined, mar.startEpochMs, mar.endEpochMs).netMinor)
        assertEquals(20_00L, SpendBreakdown.compute(rows, accounts, SpendScope.Combined, apr.startEpochMs, apr.endEpochMs).netMinor)
    }

    @Test
    fun leapYearFebruaryAndSamePeriodLastYear(): Unit {
        assertEquals(29, SpendPeriod.CalendarMonth(2024, 2).dayCount)
        val leapDay = SpendPeriod.CustomRange(LocalDate.of(2024, 2, 29), LocalDate.of(2024, 3, 1))
        assertEquals(
            SpendPeriod.CustomRange(LocalDate.of(2023, 2, 28), LocalDate.of(2023, 3, 1)),
            leapDay.samePeriodLastYear()
        )
        val endsOnLeapDay = SpendPeriod.CustomRange(LocalDate.of(2027, 2, 28), LocalDate.of(2027, 3, 1))
        assertEquals(
            endsOnLeapDay,
            SpendPeriod.CustomRange(LocalDate.of(2028, 2, 28), LocalDate.of(2028, 2, 29)).samePeriodLastYear()
        )
        assertEquals(endsOnLeapDay, SpendPeriod.RollingWindow(1, LocalDate.of(2028, 2, 29)).samePeriodLastYear())
    }

    @Test
    fun averageBasisClampsShorterMonths(): Unit {
        val mar = SpendPeriod.CalendarMonth(2026, 3)
        val r: SpendComparisonResult = SpendComparison.compare(
            emptyList(), accounts, SpendScope.Combined, mar,
            ComparisonBasis.Average(mar.lastNEquivalentPeriods(3)), // Feb 28, Jan 31, Dec 31
            nowEpochMs = ms(2026, 3, 31)
        )
        assertEquals(31, r.currentDays)
        assertTrue(r.isClamped)
        assertEquals(30, r.comparisonDays) // (28 + 31 + 31) / 3
        assertTrue(r.showPerDay)
    }

    @Test
    fun periodStartingAfterNowHasZeroDays(): Unit {
        val r: SpendComparisonResult = SpendComparison.compare(
            listOf(txn("a", 10_00L, ms(2026, 4, 5))), accounts, SpendScope.Combined,
            SpendPeriod.CalendarMonth(2026, 5),
            ComparisonBasis.Single(SpendPeriod.CalendarMonth(2026, 4)),
            nowEpochMs = ms(2026, 4, 10)
        )
        assertEquals(0, r.currentDays)
        assertEquals(0L, r.currentPerDayMinor)
        assertEquals(0L, r.current.netMinor)
        assertEquals(0, r.comparisonDays)
    }

    @Test
    fun futureDatedRowCountsInHeroTotalAndLedgerButNotSameDayComparison(): Unit {
        val now: Long = ms(2026, 3, 10)
        val rows: List<TransactionEntity> = listOf(
            txn("today", 100_00L, ms(2026, 3, 5)),
            txn("tomorrow", 70_00L, ms(2026, 3, 11))
        )
        val period: SpendPeriod = SpendPeriod.currentMonth(now)
        val hero: Long = PeriodSpend.fullPeriodSpendMinor(rows, accounts, period)
        val ledger: List<TransactionEntity> = HomeLedgerItems.forPeriod(
            rows, "", period.startEpochMs, period.endEpochMs
        )
        val cmp: SpendComparisonResult = SpendComparison.compare(
            rows, accounts, SpendScope.Combined, period,
            ComparisonBasis.Single(period.previousEquivalent()), now, sameDayToDate = true
        )
        assertEquals(170_00L, hero)
        assertEquals(setOf("today", "tomorrow"), ledger.map { it.id }.toSet())
        assertEquals(100_00L, cmp.current.netMinor)
    }

    private fun istMs(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        LocalDate.of(y, m, d).atTime(h, min).atZone(SpendPeriod.IST).toInstant().toEpochMilli()

    private fun ms(y: Int, m: Int, d: Int, h: Int = 12): Long =
        LocalDate.of(y, m, d).atStartOfDay(SpendPeriod.IST).plusHours(h.toLong()).toInstant().toEpochMilli()

    private fun account(
        id: String,
        kind: String,
        isApproved: Boolean = true,
        isArchived: Boolean = false
    ): AccountEntity = AccountEntity(
        id = id, displayName = "HDFC ••••1234", kind = kind, bankCode = "HDFC", lastDigits = "1234",
        currencyCode = "INR", creditLimitMinor = null, rewardBaseBps = null, rewardCategoryJson = null,
        colorHex = null, isArchived = isArchived, isApproved = isApproved, createdAtEpochMs = 1L,
        updatedAtEpochMs = 1L, deletedAtEpochMs = null
    )

    private fun txn(
        id: String,
        amountMinor: Long,
        at: Long,
        type: String = "DEBIT",
        accountId: String? = "card",
        merchant: String? = "QuickMart",
        categoryId: String? = null,
        tagsJson: String? = null,
        isReviewed: Boolean = true,
        dupOf: String? = null
    ): TransactionEntity = TransactionEntity(
        id = id, sourceAlertId = "alert-$id", sourceBankCode = "HDFC", type = type,
        amountMinor = amountMinor, currencyCode = "INR", channel = "UPI", instrumentType = "CREDIT_CARD",
        instrumentLastDigits = "1234", merchantName = merchant, reference = null,
        availableBalanceMinor = null, confidence = 1.0, occurredAtEpochMs = at, createdAtEpochMs = at,
        updatedAtEpochMs = at, deletedAtEpochMs = null, isReviewed = isReviewed,
        possibleDuplicateOfId = dupOf, categoryId = categoryId, accountId = accountId,
        transferCounterpartyAccountId = null, tagsJson = tagsJson
    )
}
