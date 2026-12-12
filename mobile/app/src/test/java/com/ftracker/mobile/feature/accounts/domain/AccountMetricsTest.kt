package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AccountMetricsTest {
    @Test
    fun forAccountReturnsOpenStatementMetricsAndUtilization(): Unit {
        val account: AccountEntity = creditCard(creditLimitMinor = 100_000_00L)
        val open: CardStatementEntity = openStatement(
            totalDueMinor = 25_000_00L,
            paidMinor = 5_000_00L
        )
        val paid: CardStatementEntity = open.copy(id = "st-paid", status = "PAID", paidMinor = 25_000_00L)
        val metrics: AccountGlanceMetrics = AccountMetrics.forAccount(account, listOf(paid, open))
        assertEquals(20_000_00L, metrics.outstandingMinor)
        assertEquals(80_000_00L, metrics.availableMinor)
        assertEquals(2L, metrics.nextDueEpochMs)
        assertEquals("PARTIAL", metrics.nextDueStatus)
        assertEquals(20, metrics.utilizationPct)
        assertEquals("st-1", metrics.openStatementId)
    }

    @Test
    fun utilizationTargetDefaultsTo30AndFlagsAtOrAboveIt(): Unit {
        val account: AccountEntity = creditCard(creditLimitMinor = 100_000_00L)
        val under: AccountGlanceMetrics =
            AccountMetrics.forAccount(account, listOf(openStatement(totalDueMinor = 29_000_00L, paidMinor = 0L)))
        assertEquals(30, under.utilizationTargetPercent)
        assertEquals(false, under.isAboveUtilizationTarget)
        val over: AccountGlanceMetrics =
            AccountMetrics.forAccount(account, listOf(openStatement(totalDueMinor = 30_000_00L, paidMinor = 0L)))
        assertEquals(true, over.isAboveUtilizationTarget)
        val off: AccountGlanceMetrics = AccountMetrics.forAccount(
            account.copy(utilizationTargetPercent = 0),
            listOf(openStatement(totalDueMinor = 90_000_00L, paidMinor = 0L))
        )
        assertEquals(null, off.utilizationTargetPercent)
        assertEquals(false, off.isAboveUtilizationTarget)
        val noLimit: AccountGlanceMetrics = AccountMetrics.forAccount(
            account.copy(creditLimitMinor = null),
            listOf(openStatement(totalDueMinor = 90_000_00L, paidMinor = 0L))
        )
        assertEquals(null, noLimit.utilizationTargetPercent)
        assertEquals(false, noLimit.isAboveUtilizationTarget)
    }

    @Test
    fun forAccountKeepsBilledFloorWhenTxnNetIsBelowOutstanding(): Unit {
        val account: AccountEntity = creditCard(creditLimitMinor = 200_000_00L)
        val open: CardStatementEntity = openStatement(
            totalDueMinor = 50_000_00L,
            paidMinor = 10_000_00L,
            status = "OPEN"
        )
        val metrics: AccountGlanceMetrics = AccountMetrics.forAccount(
            account,
            listOf(open),
            listOf(txn(amountMinor = 1_000_00L))
        )
        assertEquals(40_000_00L, metrics.outstandingMinor)
        assertEquals(160_000_00L, metrics.availableMinor)
        assertEquals(20, metrics.utilizationPct)
    }

    @Test
    fun forAccountRaisesUsageWhenDebitNetExceedsStatementOutstanding(): Unit {
        val account: AccountEntity = creditCard(creditLimitMinor = 200_000_00L)
        val open: CardStatementEntity = openStatement(
            totalDueMinor = 50_000_00L,
            paidMinor = 10_000_00L,
            status = "OPEN"
        )
        val metrics: AccountGlanceMetrics = AccountMetrics.forAccount(
            account,
            listOf(open),
            listOf(txn(id = "big", amountMinor = 55_000_00L))
        )
        assertEquals(40_000_00L, metrics.outstandingMinor)
        assertEquals(145_000_00L, metrics.availableMinor)
        assertEquals(28, metrics.utilizationPct)
    }

    @Test
    fun forAccountUsesNetDebitMinusCreditWithoutOpenStatement(): Unit {
        val account: AccountEntity = creditCard(creditLimitMinor = 200_000_00L)
        val metrics: AccountGlanceMetrics = AccountMetrics.forAccount(
            account,
            emptyList(),
            listOf(
                txn(id = "d", amountMinor = 10_000_00L),
                txn(id = "c", amountMinor = 2_000_00L, type = "CREDIT")
            )
        )
        assertNull(metrics.outstandingMinor)
        assertEquals(192_000_00L, metrics.availableMinor)
        assertEquals(4, metrics.utilizationPct)
    }

    @Test
    fun forAccountReducesUsageByCreditCardRepaymentAmount(): Unit {
        val account: AccountEntity = creditCard(creditLimitMinor = 10_000_00L)
        val metrics: AccountGlanceMetrics = AccountMetrics.forAccount(
            account,
            emptyList(),
            listOf(
                txn(id = "spend", amountMinor = 5_000_00L),
                txn(id = "repay", amountMinor = 1_567_00L, type = "CREDIT")
            )
        )
        assertEquals(6_567_00L, metrics.availableMinor)
        assertEquals(34, metrics.utilizationPct)
    }

    @Test
    fun forAccountReducesUsageByCashbackCredit(): Unit {
        val account: AccountEntity = creditCard(creditLimitMinor = 10_000_00L)
        val metrics: AccountGlanceMetrics = AccountMetrics.forAccount(
            account,
            emptyList(),
            listOf(
                txn(id = "spend", amountMinor = 5_000_00L),
                txn(id = "cashback", amountMinor = 50_00L, type = "CREDIT")
            )
        )
        assertEquals(5_050_00L, metrics.availableMinor)
        assertEquals(50, metrics.utilizationPct)
    }

    @Test
    fun forAccountPrefersLatestBankReportedAvailableBalance(): Unit {
        val account: AccountEntity = creditCard(creditLimitMinor = 200_000_00L)
        val open: CardStatementEntity = openStatement(
            totalDueMinor = 50_000_00L,
            paidMinor = 10_000_00L,
            status = "OPEN"
        )
        val metrics: AccountGlanceMetrics = AccountMetrics.forAccount(
            account,
            listOf(open),
            listOf(
                txn(id = "old", amountMinor = 55_000_00L, occurredAtEpochMs = 8L),
                txn(
                    id = "bal",
                    amountMinor = 100_00L,
                    availableBalanceMinor = 150_000_00L,
                    occurredAtEpochMs = 12L
                )
            )
        )
        assertEquals(150_000_00L, metrics.availableMinor)
        assertEquals(25, metrics.utilizationPct)
        assertEquals(40_000_00L, metrics.outstandingMinor)
    }

    @Test
    fun forAccountWithoutOpenStatementIsEmpty(): Unit {
        val account: AccountEntity = creditCard(creditLimitMinor = 100_000_00L)
        val metrics: AccountGlanceMetrics = AccountMetrics.forAccount(account, emptyList())
        assertNull(metrics.outstandingMinor)
        assertNull(metrics.openStatementId)
    }

    @Test
    fun estimateRewardsMinorUsesBaseBpsAndCategoryOverride(): Unit {
        val account: AccountEntity = creditCard(creditLimitMinor = 100_000_00L).copy(
            rewardBaseBps = 100,
            rewardCategoryJson = """{"dining":200}"""
        )
        val actual: Long = AccountMetrics.estimateRewardsMinor(
            account = account,
            transactions = listOf(
                txn(id = "base", amountMinor = 1_000_00L, occurredAtEpochMs = 10L),
                txn(
                    id = "dine",
                    amountMinor = 1_000_00L,
                    occurredAtEpochMs = 11L,
                    categoryId = "dining"
                ),
                txn(id = "credit", amountMinor = 1_000_00L, type = "CREDIT", occurredAtEpochMs = 12L),
                txn(id = "old", amountMinor = 1_000_00L, occurredAtEpochMs = 1L),
                txn(id = "other", amountMinor = 1_000_00L, occurredAtEpochMs = 10L).copy(
                    accountId = "acc-2"
                )
            ),
            startMs = 5L,
            endMs = 20L
        )
        assertEquals(3_000L, actual)
    }

    @Test
    fun estimateRewardsIgnoresRepaymentDuplicateUnreviewedAndUsesIstMonth(): Unit {
        val account: AccountEntity = creditCard(creditLimitMinor = 100_000_00L).copy(rewardBaseBps = 100)
        val ist: java.time.ZoneId = java.time.ZoneId.of("Asia/Kolkata")
        // 2026-03-31 20:00 UTC is 2026-04-01 01:30 IST: April in IST, March in UTC.
        val aprilIst: Long = java.time.Instant.parse("2026-03-31T20:00:00Z").toEpochMilli()
        val rows: List<TransactionEntity> = listOf(
            txn(id = "ok", amountMinor = 1_000_00L, occurredAtEpochMs = aprilIst),
            txn(id = "rp", amountMinor = 1_000_00L, occurredAtEpochMs = aprilIst).copy(tagsJson = """["repayment"]"""),
            txn(id = "bp", amountMinor = 1_000_00L, occurredAtEpochMs = aprilIst).copy(tagsJson = """["bill_payment"]"""),
            txn(id = "du", amountMinor = 1_000_00L, occurredAtEpochMs = aprilIst).copy(possibleDuplicateOfId = "ok"),
            txn(id = "un", amountMinor = 1_000_00L, occurredAtEpochMs = aprilIst).copy(isReviewed = false)
        )
        val now: Long = java.time.Instant.parse("2026-04-15T06:00:00Z").toEpochMilli()
        assertEquals(1_000L, AccountMetrics.estimateRewardsMtd(account, rows, now))
        assertEquals(1_000L, AccountMetrics.estimateRewardsMtd(account, rows, now, ist))
        assertEquals(0L, AccountMetrics.estimateRewardsMtd(account, rows, now, java.time.ZoneOffset.UTC))
    }

    @Test
    fun estimateRewardsMinorIsZeroWithoutBps(): Unit {
        val account: AccountEntity = creditCard(creditLimitMinor = 100_000_00L)
        val actual: Long = AccountMetrics.estimateRewardsMinor(
            account = account,
            transactions = listOf(txn(amountMinor = 1_000_00L)),
            startMs = 0L,
            endMs = 20L
        )
        assertEquals(0L, actual)
    }

    @Test
    fun forUnapprovedAccountStillShowsDueMetrics(): Unit {
        val account: AccountEntity = creditCard(creditLimitMinor = 100_000_00L).copy(isApproved = false)
        val open: CardStatementEntity = openStatement(
            totalDueMinor = 25_000_00L,
            paidMinor = 0L,
            status = "OVERDUE"
        )
        val metrics: AccountGlanceMetrics = AccountMetrics.forAccount(account, listOf(open))
        assertEquals(25_000_00L, metrics.outstandingMinor)
        assertEquals("OVERDUE", metrics.nextDueStatus)
        assertEquals(open.id, metrics.openStatementId)
    }

    private fun creditCard(creditLimitMinor: Long): AccountEntity {
        return AccountEntity(
            id = "acc-1",
            displayName = "HDFC",
            kind = "CREDIT_CARD",
            bankCode = "HDFC",
            lastDigits = "1234",
            currencyCode = "INR",
            creditLimitMinor = creditLimitMinor,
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

    private fun openStatement(
        totalDueMinor: Long,
        paidMinor: Long,
        status: String = "PARTIAL"
    ): CardStatementEntity {
        return CardStatementEntity(
            id = "st-1",
            accountId = "acc-1",
            sourceAlertId = null,
            totalDueMinor = totalDueMinor,
            minimumDueMinor = 1_000_00L,
            dueDateEpochMs = 2L,
            statementDateEpochMs = null,
            paidMinor = paidMinor,
            status = status,
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L,
            deletedAtEpochMs = null
        )
    }

    private fun txn(
        id: String = "tx-1",
        amountMinor: Long,
        type: String = "DEBIT",
        availableBalanceMinor: Long? = null,
        occurredAtEpochMs: Long = 10L,
        categoryId: String? = null
    ): TransactionEntity {
        return TransactionEntity(
            id = id,
            sourceAlertId = "alert-$id",
            sourceBankCode = "HDFC",
            type = type,
            amountMinor = amountMinor,
            currencyCode = "INR",
            channel = "UPI",
            instrumentType = "CREDIT_CARD",
            instrumentLastDigits = "1234",
            merchantName = null,
            reference = null,
            availableBalanceMinor = availableBalanceMinor,
            confidence = 1.0,
            occurredAtEpochMs = occurredAtEpochMs,
            createdAtEpochMs = occurredAtEpochMs,
            updatedAtEpochMs = occurredAtEpochMs,
            deletedAtEpochMs = null,
            isReviewed = true,
            possibleDuplicateOfId = null,
            categoryId = categoryId,
            accountId = "acc-1",
            transferCounterpartyAccountId = null
        )
    }
}
