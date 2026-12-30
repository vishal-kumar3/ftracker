package com.ftracker.mobile.feature.accounts.presentation

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CardDetailBillCyclesTest {
    @Test
    fun noStatementsUsesCurrentCycleAndIncludesClosingDay() {
        val inputAccount: AccountEntity = AccountEntity(
            id = "fake-card",
            displayName = "Sample card",
            kind = "CREDIT_CARD",
            bankCode = "SAMPLE",
            lastDigits = "1234",
            currencyCode = "INR",
            creditLimitMinor = 100_000L,
            rewardBaseBps = null,
            rewardCategoryJson = null,
            colorHex = null,
            isArchived = false,
            isApproved = true,
            createdAtEpochMs = 0L,
            updatedAtEpochMs = 0L,
            deletedAtEpochMs = null,
            statementDay = 31
        )
        val inputNowEpochMs: Long = LocalDate.of(2026, 12, 31)
            .atTime(12, 0)
            .atZone(SpendPeriod.IST)
            .toInstant()
            .toEpochMilli()
        val actualOptions: List<CardDetailBillOption> = CardDetailBillCycles.options(
            account = inputAccount,
            statements = emptyList(),
            nowEpochMs = inputNowEpochMs
        )
        val actualPeriod: SpendPeriod = actualOptions.single().period
        val closingDayRowEpochMs: Long = LocalDate.of(2026, 12, 31)
            .atTime(20, 0)
            .atZone(SpendPeriod.IST)
            .toInstant()
            .toEpochMilli()
        val nextDayRowEpochMs: Long = LocalDate.of(2027, 1, 1)
            .atStartOfDay(SpendPeriod.IST)
            .toInstant()
            .toEpochMilli()
        assertEquals(LocalDate.of(2026, 12, 1), actualPeriod.startDate)
        assertEquals(LocalDate.of(2027, 1, 1), actualPeriod.endDateExclusive)
        assertTrue(closingDayRowEpochMs >= actualPeriod.startEpochMs)
        assertTrue(closingDayRowEpochMs < actualPeriod.endEpochMs)
        assertTrue(nextDayRowEpochMs >= actualPeriod.endEpochMs)
    }
}
