package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AccountMetricsTest {
    @Test
    fun forAccountReturnsOpenStatementMetricsAndUtilization(): Unit {
        val account: AccountEntity = AccountEntity(
            id = "acc-1",
            displayName = "HDFC",
            kind = "CREDIT_CARD",
            bankCode = "HDFC",
            lastDigits = "1234",
            currencyCode = "INR",
            creditLimitMinor = 100_000_00L,
            rewardBaseBps = null,
            rewardCategoryJson = null,
            colorHex = null,
            isArchived = false,
            isApproved = true,
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L,
            deletedAtEpochMs = null
        )
        val open: CardStatementEntity = CardStatementEntity(
            id = "st-1",
            accountId = "acc-1",
            sourceAlertId = null,
            totalDueMinor = 25_000_00L,
            minimumDueMinor = 1_000_00L,
            dueDateEpochMs = 2L,
            statementDateEpochMs = null,
            paidMinor = 5_000_00L,
            status = "PARTIAL",
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L,
            deletedAtEpochMs = null
        )
        val paid: CardStatementEntity = open.copy(id = "st-paid", status = "PAID", paidMinor = 25_000_00L)
        val metrics: AccountGlanceMetrics = AccountMetrics.forAccount(account, listOf(paid, open))
        assertEquals(20_000_00L, metrics.outstandingMinor)
        assertEquals(2L, metrics.nextDueEpochMs)
        assertEquals("PARTIAL", metrics.nextDueStatus)
        assertEquals(20, metrics.utilizationPct)
        assertEquals("st-1", metrics.openStatementId)
    }

    @Test
    fun forAccountWithoutOpenStatementIsEmpty(): Unit {
        val account: AccountEntity = AccountEntity(
            id = "acc-1",
            displayName = "HDFC",
            kind = "CREDIT_CARD",
            bankCode = "HDFC",
            lastDigits = "1234",
            currencyCode = "INR",
            creditLimitMinor = 100_000_00L,
            rewardBaseBps = null,
            rewardCategoryJson = null,
            colorHex = null,
            isArchived = false,
            isApproved = true,
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L,
            deletedAtEpochMs = null
        )
        val metrics: AccountGlanceMetrics = AccountMetrics.forAccount(account, emptyList())
        assertNull(metrics.outstandingMinor)
        assertNull(metrics.openStatementId)
    }
}
