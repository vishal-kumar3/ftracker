package com.ftracker.mobile.feature.home.presentation

import com.ftracker.mobile.R
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.home.domain.PeriodSpendComparison
import com.ftracker.mobile.feature.home.domain.PeriodSpendSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HomeAttentionTest {
    @Test
    fun resolveHeadlineRes_prioritizesCaptureThenPendingThenDues(): Unit {
        assertEquals(
            R.string.home_attention_capture_off,
            HomeAttention.resolveHeadlineRes(
                isListenerEnabled = false,
                pendingCount = 3,
                dueAttentionCount = 2
            )
        )
        assertEquals(
            R.string.home_attention_pending,
            HomeAttention.resolveHeadlineRes(
                isListenerEnabled = true,
                pendingCount = 1,
                dueAttentionCount = 2
            )
        )
        assertEquals(
            R.string.home_attention_dues,
            HomeAttention.resolveHeadlineRes(
                isListenerEnabled = true,
                pendingCount = 0,
                dueAttentionCount = 1
            )
        )
        assertEquals(
            R.string.home_attention_clear,
            HomeAttention.resolveHeadlineRes(
                isListenerEnabled = true,
                pendingCount = 0,
                dueAttentionCount = 0
            )
        )
    }

    @Test
    fun needsRows_ordersCaptureInboxDues(): Unit {
        val state: HomeUiState = loaded().copy(pendingCount = 2, dueAttentionCount = 1)
        assertEquals(
            listOf(HomeNeedsRow.CAPTURE_OFF, HomeNeedsRow.INBOX, HomeNeedsRow.DUES),
            HomeAttention.needsRows(state)
        )
    }

    @Test
    fun needsRows_emptyWhenClear(): Unit {
        val state: HomeUiState = loaded().copy(isListenerEnabled = true)
        assertEquals(emptyList(), HomeAttention.needsRows(state))
        assertTrue(HomeAttention.showsAllClear(state))
        assertFalse(HomeAttention.showsNeeds(state))
    }

    @Test
    fun isFirstRun_onlyWhenCaptureOffAndNoData(): Unit {
        assertTrue(HomeAttention.isFirstRun(loaded()))
        assertFalse(HomeAttention.isFirstRun(loaded().copy(isListenerEnabled = true)))
        assertFalse(HomeAttention.isFirstRun(loaded().copy(pendingCount = 1)))
    }

    @Test
    fun isFirstRun_falseUntilPeriodSpendLoads(): Unit {
        val beforeLoad: HomeUiState = HomeUiState()
        assertFalse(HomeAttention.isFirstRun(beforeLoad))
        assertFalse(HomeAttention.showsAllClear(beforeLoad))
        assertFalse(HomeAttention.showsNeeds(beforeLoad))
    }

    @Test
    fun isFirstRun_falseAfterAnApprovedAccountExists(): Unit {
        val account: AccountEntity = AccountEntity(
            id = "bank",
            displayName = "Sample Savings",
            kind = "BANK",
            bankCode = "SBI",
            lastDigits = "1234",
            currencyCode = "INR",
            creditLimitMinor = null,
            rewardBaseBps = null,
            rewardCategoryJson = null,
            colorHex = null,
            isArchived = false,
            isApproved = true,
            createdAtEpochMs = 0L,
            updatedAtEpochMs = 0L,
            deletedAtEpochMs = null
        )
        assertFalse(HomeAttention.isFirstRun(loaded().copy(accounts = listOf(account))))
    }

    private fun loaded(): HomeUiState {
        return HomeUiState(
            periodSpend = PeriodSpendSummary(
                spendMinor = 0L,
                comparisonMinor = null,
                comparison = PeriodSpendComparison.NONE,
                monthLabel = "Oct"
            ),
            nowEpochMs = 1L
        )
    }
}
