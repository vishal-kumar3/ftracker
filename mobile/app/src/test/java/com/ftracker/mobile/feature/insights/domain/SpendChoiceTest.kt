package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpendChoiceTest {
    private val now: Long = LocalDate.of(2026, 11, 15).atTime(12, 0).atZone(ZoneId.of("Asia/Kolkata")).toInstant().toEpochMilli()

    @Test
    fun defaultsToThisMonthPreviousSameDay(): Unit {
        val resolved: ResolvedSpendChoice = SpendChoice().resolve(now)
        assertEquals(SpendPeriod.CalendarMonth(2026, 11), resolved.period)
        assertEquals(ComparisonBasis.Single(SpendPeriod.CalendarMonth(2026, 10)), resolved.basis)
        assertTrue(SpendChoice().sameDayToDate)
    }

    @Test
    fun customInclusiveDatesBecomeHalfOpenRange(): Unit {
        val choice: SpendChoice = SpendChoice(
            period = PeriodChoice.Custom(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 20))
        )
        val period: SpendPeriod = choice.resolve(now).period
        assertEquals(SpendPeriod.CustomRange(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 21)), period)
        assertEquals(20, period.dayCount)
    }

    @Test
    fun rollingAndAverageResolve(): Unit {
        val resolved: ResolvedSpendChoice = SpendChoice(PeriodChoice.Last30Days, ComparisonChoice.Average3).resolve(now)
        assertEquals(LocalDate.of(2026, 10, 17), resolved.period.startDate)
        assertEquals(3, (resolved.basis as ComparisonBasis.Average).periods.size)
    }

    @Test
    fun storedValuesFallBackToDefaultsWhenInvalid(): Unit {
        assertEquals(SpendChoice(), SpendChoice.fromStored(null, null, null, null, null, null, null))
        assertEquals(
            SpendChoice(),
            SpendChoice.fromStored("custom", "2026-10-09", "2026-10-01", "nope", null, null, null)
        )
        assertEquals(
            SpendChoice(PeriodChoice.LastMonth, ComparisonChoice.SameLastYear, false),
            SpendChoice.fromStored("last_month", null, null, "last_year", null, null, false)
        )
    }

    @Test
    fun customRoundTripsThroughStoredKeys(): Unit {
        val saved: SpendChoice = SpendChoice(
            PeriodChoice.Custom(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 20)),
            ComparisonChoice.Custom(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 10)),
            false
        )
        val restored: SpendChoice = SpendChoice.fromStored(
            SpendChoice.periodKey(saved.period), "2026-10-01", "2026-10-20",
            SpendChoice.comparisonKey(saved.comparison), "2026-09-01", "2026-09-10", false
        )
        assertEquals(saved, restored)
    }

    @Test
    fun labelsReadInPlainLanguage(): Unit {
        val today: LocalDate = LocalDate.of(2026, 11, 15)
        val resolved: ResolvedSpendChoice = SpendChoice(comparison = ComparisonChoice.SameLastYear).resolve(now)
        assertEquals("November", SpendLabels.period(resolved.period, today, Locale.ENGLISH, TestSpendLabelText))
        assertEquals("November 2025", SpendLabels.comparison(resolved.basis, today, Locale.ENGLISH, TestSpendLabelText))
        val rolling: SpendPeriod = SpendPeriod.rollingEndingToday(30, now)
        assertEquals("Last 30 days", SpendLabels.period(rolling, today, Locale.ENGLISH, TestSpendLabelText))
        assertEquals("1 Oct–20 Oct", SpendLabels.range(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 20), today, Locale.ENGLISH))
        val avg: ComparisonBasis = SpendChoice(comparison = ComparisonChoice.Average3).resolve(now).basis
        assertEquals("the average of the last 3 months", SpendLabels.comparison(avg, today, Locale.ENGLISH, TestSpendLabelText))
        assertFailsWith<IllegalArgumentException> { SpendPeriod.CustomRange(today, today) }
    }

    private val april2: Long =
        LocalDate.of(2026, 4, 2).atTime(12, 0).atZone(ZoneId.of("Asia/Kolkata")).toInstant().toEpochMilli()

    @Test
    fun storedCycleAndScopeRoundTripThroughKeys(): Unit {
        val stored: SpendChoice = SpendChoice.fromStored(
            "this_cycle", null, null, "previous", null, null, true, scopeAccountId = "acct-c"
        )
        assertEquals(PeriodChoice.ThisCycle, stored.period)
        assertEquals(SpendScope.Account("acct-c"), stored.scope)
        assertEquals("last_cycle", SpendChoice.periodKey(PeriodChoice.LastCycle))
        assertEquals(
            SpendScope.Combined,
            SpendChoice.fromStored(null, null, null, null, null, null, null, scopeAccountId = " ").scope
        )
    }

    @Test
    fun cycleResolvesOnlyForAnAccountWithADay(): Unit {
        val card: SpendChoice = SpendChoice(period = PeriodChoice.ThisCycle, scope = SpendScope.Account("acct-c"))
        assertEquals(SpendPeriod.CardCycle(4, 2026, 4), card.resolve(april2, 4).period)
        assertEquals(
            SpendPeriod.CardCycle(4, 2026, 3),
            card.copy(period = PeriodChoice.LastCycle).resolve(april2, 4).period
        )
        assertEquals(
            SpendPeriod.CalendarMonth(2026, 4),
            SpendChoice(period = PeriodChoice.ThisCycle).resolve(april2, 4).period
        )
    }

    @Test
    fun sanitizeFallsBackSafely(): Unit {
        val gone: SpendChoice = SpendChoice(period = PeriodChoice.ThisCycle, scope = SpendScope.Account("gone"))
        assertEquals(SpendChoice(), gone.sanitize(accountExists = false, statementDay = null))
        assertEquals(
            SpendChoice(scope = SpendScope.Account("gone")),
            gone.sanitize(accountExists = true, statementDay = null)
        )
        assertEquals(
            PeriodChoice.ThisMonth,
            SpendChoice(period = PeriodChoice.LastCycle).sanitize(accountExists = false, statementDay = 4).period
        )
        assertEquals(gone, gone.sanitize(accountExists = true, statementDay = 4))
    }

    @Test
    fun archivedOrUnapprovedScopeFallsBackToCombinedThisMonth(): Unit {
        fun card(isArchived: Boolean, isApproved: Boolean): AccountEntity = AccountEntity(
            id = "acct-c", displayName = "AXIS ••••1234", kind = "CREDIT_CARD", bankCode = "AXIS", lastDigits = "1234",
            currencyCode = "INR", creditLimitMinor = 10_000_000L, rewardBaseBps = null, rewardCategoryJson = null,
            colorHex = null, isArchived = isArchived, isApproved = isApproved, createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L, deletedAtEpochMs = null, statementDay = 4
        )
        val stored: SpendChoice = SpendChoice(period = PeriodChoice.ThisCycle, scope = SpendScope.Account("acct-c"))
        val hidden: List<AccountEntity> = listOf(
            card(isArchived = true, isApproved = true),
            card(isArchived = false, isApproved = false)
        )
        for (account: AccountEntity in hidden) {
            val actual: EffectiveSpendChoice = stored.effective(listOf(account), emptyList())
            assertEquals(SpendChoice(), actual.choice)
            assertNull(actual.account)
            assertNull(actual.statementDay)
        }
        assertEquals(stored, stored.effective(listOf(card(isArchived = false, isApproved = true)), emptyList()).choice)
    }

    @Test
    fun pickingAScopePicksItsDefaultPeriod(): Unit {
        val base: SpendChoice = SpendChoice(period = PeriodChoice.Last30Days)
        assertEquals(PeriodChoice.ThisCycle, base.withScope(SpendScope.Account("acct-c"), 4).period)
        assertEquals(PeriodChoice.ThisMonth, base.withScope(SpendScope.Account("acct-b"), null).period)
        assertEquals(PeriodChoice.ThisMonth, base.withScope(SpendScope.Combined, null).period)
        assertEquals(
            PeriodChoice.ThisMonth,
            base.withScope(SpendScope.Selected(listOf("acct-c", "acct-m")), 4).period
        )
        assertEquals(
            SpendScope.Selected(listOf("acct-c", "acct-m")),
            base.withScope(SpendScope.Selected(listOf("acct-c", "acct-m")), 4).scope
        )
    }

    @Test
    fun selectedScopeIncludesOnlyThoseAccountsAndDropsCash(): Unit {
        val selected: SpendScope = SpendScope.Selected(listOf("card", "bank"))
        val cardRow: TransactionEntity = txn("card-row", "card")
        val bankRow: TransactionEntity = txn("bank-row", "bank")
        val cashRow: TransactionEntity = txn("cash-row", null)
        val otherRow: TransactionEntity = txn("other-row", "gone")
        assertTrue(selected.includes(cardRow, emptyList()))
        assertTrue(selected.includes(bankRow, emptyList()))
        assertFalse(selected.includes(cashRow, emptyList()))
        assertFalse(selected.includes(otherRow, emptyList()))
        assertTrue(SpendScope.Combined.includes(cashRow, emptyList()))
        assertTrue(SpendScope.Account("card").includes(cardRow, emptyList()))
        assertFalse(SpendScope.Account("card").includes(cashRow, emptyList()))
    }

    @Test
    fun ofIdsCollapsesToCombinedAccountOrSortedSelected(): Unit {
        assertEquals(SpendScope.Combined, SpendScope.ofIds(emptyList()))
        assertEquals(SpendScope.Account("acct-c"), SpendScope.ofIds(listOf("acct-c")))
        assertEquals(
            SpendScope.Selected(listOf("acct-c", "acct-m")),
            SpendScope.ofIds(listOf("acct-m", "acct-c", "acct-m"))
        )
    }

    @Test
    fun tappingTheOnlySelectedAccountKeepsOneAccountScope(): Unit {
        assertEquals(listOf("acct-c"), SpendScope.nextIdsAfterToggle(listOf("acct-c"), "acct-c"))
        assertEquals(listOf("acct-c"), SpendScope.nextIdsAfterToggle(listOf("acct-c", "acct-m"), "acct-m"))
        assertEquals(listOf("acct-c", "acct-m"), SpendScope.nextIdsAfterToggle(listOf("acct-c"), "acct-m"))
        assertEquals(listOf("acct-c"), SpendScope.nextIdsAfterToggle(emptyList(), "acct-c"))
    }

    @Test
    fun storedSelectedIdsRoundTripAndOldAccountIdStillWorks(): Unit {
        val selected: SpendChoice = SpendChoice.fromStored(
            "this_month", null, null, "previous", null, null, true,
            scopeAccountId = null, hideInvestments = null, scopeAccountIds = "acct-m,acct-c"
        )
        assertEquals(SpendScope.Selected(listOf("acct-c", "acct-m")), selected.scope)
        assertEquals(
            SpendScope.Account("acct-c"),
            SpendChoice.fromStored(
                "this_cycle", null, null, "previous", null, null, true, scopeAccountId = "acct-c"
            ).scope
        )
        assertEquals(SpendScope.Combined, SpendChoice.fromStored(null, null, null, null, null, null, null).scope)
        assertEquals(
            SpendScope.Combined,
            SpendChoice.fromStored(
                null, null, null, null, null, null, null, scopeAccountIds = " "
            ).scope
        )
    }

    @Test
    fun selectedNeverResolvesACycle(): Unit {
        val stored: SpendChoice = SpendChoice.fromStored(
            "this_cycle", null, null, "previous", null, null, true,
            scopeAccountIds = "acct-m,acct-c"
        )
        assertEquals(SpendScope.Selected(listOf("acct-c", "acct-m")), stored.scope)
        assertEquals(SpendPeriod.CalendarMonth(2026, 4), stored.resolve(april2, 4).period)
        assertEquals(
            SpendPeriod.CalendarMonth(2026, 4),
            stored.copy(period = PeriodChoice.LastCycle).resolve(april2, 4).period
        )
    }

    @Test
    fun selectedEffectiveDropsGoneArchivedAndUnapprovedIds(): Unit {
        fun card(
            id: String,
            isArchived: Boolean = false,
            isApproved: Boolean = true,
            deletedAtEpochMs: Long? = null
        ): AccountEntity = AccountEntity(
            id = id, displayName = "HDFC ••••1234", kind = "CREDIT_CARD", bankCode = "HDFC", lastDigits = "1234",
            currencyCode = "INR", creditLimitMinor = 10_000_000L, rewardBaseBps = null, rewardCategoryJson = null,
            colorHex = null, isArchived = isArchived, isApproved = isApproved, createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L, deletedAtEpochMs = deletedAtEpochMs, statementDay = 4
        )
        val liveC: AccountEntity = card("acct-c")
        val liveM: AccountEntity = card("acct-m")
        val stored: SpendChoice = SpendChoice(
            period = PeriodChoice.ThisCycle,
            scope = SpendScope.Selected(listOf("acct-c", "acct-m", "gone"))
        )
        val twoLeft: EffectiveSpendChoice = stored.effective(
            listOf(liveC, liveM, card("gone", deletedAtEpochMs = 1L), card("acct-x", isArchived = true)),
            emptyList()
        )
        assertEquals(SpendScope.Selected(listOf("acct-c", "acct-m")), twoLeft.choice.scope)
        assertEquals(PeriodChoice.ThisMonth, twoLeft.choice.period)
        assertNull(twoLeft.account)
        assertNull(twoLeft.statementDay)
        val oneLeft: EffectiveSpendChoice = stored.effective(
            listOf(liveC, card("acct-m", isApproved = false)),
            emptyList()
        )
        assertEquals(SpendScope.Account("acct-c"), oneLeft.choice.scope)
        assertEquals(liveC, oneLeft.account)
        val noneLeft: EffectiveSpendChoice = stored.copy(period = PeriodChoice.Last30Days).effective(
            listOf(card("acct-c", isArchived = true), card("acct-m", isApproved = false)),
            emptyList()
        )
        assertEquals(SpendChoice(), noneLeft.choice)
        assertNull(noneLeft.account)
        assertNull(noneLeft.statementDay)
    }

    private fun txn(id: String, accountId: String?): TransactionEntity = TransactionEntity(
        id = id, sourceAlertId = "alert-$id", sourceBankCode = "HDFC", type = "DEBIT",
        amountMinor = 100_00L, currencyCode = "INR", channel = "UPI", instrumentType = "CREDIT_CARD",
        instrumentLastDigits = "1234", merchantName = "SAMPLE SHOP", reference = null,
        availableBalanceMinor = null, confidence = 1.0, occurredAtEpochMs = 1L, createdAtEpochMs = 1L,
        updatedAtEpochMs = 1L, deletedAtEpochMs = null, isReviewed = true, possibleDuplicateOfId = null,
        categoryId = null, accountId = accountId, transferCounterpartyAccountId = null
    )
}
