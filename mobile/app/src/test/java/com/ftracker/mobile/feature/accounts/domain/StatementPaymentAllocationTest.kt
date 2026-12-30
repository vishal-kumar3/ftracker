package com.ftracker.mobile.feature.accounts.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class StatementPaymentAllocationTest {
    private val day: Long = 86_400_000L
    private val march: StatementSlot = StatementSlot(id = "stmt-mar", effectiveDateEpochMs = 10 * day, dueDateEpochMs = 30 * day, totalDueMinor = 50_000L)
    private val april: StatementSlot = StatementSlot(id = "stmt-apr", effectiveDateEpochMs = 40 * day, dueDateEpochMs = 60 * day, totalDueMinor = 2_000_000L)

    @Test
    fun paymentGoesToLatestStatementOnOrBeforeIt(): Unit {
        val links: List<StatementPaymentLink> = StatementPaymentAllocation.allocate(
            statements = listOf(march, april),
            payments = listOf(CardPayment(id = "pay-1", occurredAtEpochMs = 45 * day, amountMinor = 2_000_000L))
        )
        assertEquals(listOf(StatementPaymentLink("stmt-apr", "pay-1", 2_000_000L)), links)
    }

    @Test
    fun paymentBeforeStatementDateDoesNotPayIt(): Unit {
        val links: List<StatementPaymentLink> = StatementPaymentAllocation.allocate(
            statements = listOf(april),
            payments = listOf(CardPayment(id = "pay-early", occurredAtEpochMs = 39 * day, amountMinor = 500_000L))
        )
        assertEquals(emptyList(), links)
    }

    @Test
    fun paymentLargerThanOldSmallBillPaysItAndKeepsTheRestAsCredit(): Unit {
        val payment: CardPayment = CardPayment(id = "pay-big", occurredAtEpochMs = 20 * day, amountMinor = 2_000_000L)
        val beforeApril: List<StatementPaymentLink> = StatementPaymentAllocation.allocate(listOf(march), listOf(payment))
        assertEquals(listOf(StatementPaymentLink("stmt-mar", "pay-big", 50_000L)), beforeApril)
        val withApril: List<StatementPaymentLink> = StatementPaymentAllocation.allocate(listOf(march, april), listOf(payment))
        assertEquals(beforeApril, withApril)
    }

    @Test
    fun paidLatestStatementSendsTheNextPaymentToAnOlderOpenOne(): Unit {
        val links: List<StatementPaymentLink> = StatementPaymentAllocation.allocate(
            statements = listOf(march, april),
            payments = listOf(
                CardPayment(id = "pay-a", occurredAtEpochMs = 41 * day, amountMinor = 2_000_000L),
                CardPayment(id = "pay-b", occurredAtEpochMs = 42 * day, amountMinor = 30_000L)
            )
        )
        assertEquals(
            listOf(
                StatementPaymentLink("stmt-apr", "pay-a", 2_000_000L),
                StatementPaymentLink("stmt-mar", "pay-b", 30_000L)
            ),
            links
        )
    }

    @Test
    fun repostedStatementIsPaidOnceAndReplayIsStable(): Unit {
        val repost: StatementSlot = april.copy(id = "stmt-apr-repost")
        val payments: List<CardPayment> = listOf(
            CardPayment(id = "pay-2", occurredAtEpochMs = 50 * day, amountMinor = 1_200_000L),
            CardPayment(id = "pay-1", occurredAtEpochMs = 45 * day, amountMinor = 800_000L)
        )
        val links: List<StatementPaymentLink> = StatementPaymentAllocation.allocate(listOf(april, repost, march), payments)
        assertEquals(2_000_000L, links.sumOf { link -> link.amountMinor })
        assertEquals(setOf("stmt-apr"), links.map { link -> link.statementId }.toSet())
        assertEquals(links, StatementPaymentAllocation.allocate(listOf(march, repost, april), payments.reversed()))
    }

    @Test
    fun undoingAPaymentDropsItsLink(): Unit {
        val payment: CardPayment = CardPayment(id = "pay-1", occurredAtEpochMs = 45 * day, amountMinor = 2_000_000L)
        assertEquals(1, StatementPaymentAllocation.allocate(listOf(april), listOf(payment)).size)
        assertEquals(emptyList(), StatementPaymentAllocation.allocate(listOf(april), emptyList()))
    }

    @Test
    fun handPartThenDetectedRestAddUp(): Unit {
        val hand: HandPayment = hand(amountMinor = 500_000L, recordedAt = 42)
        val rest: CardPayment = CardPayment(id = "pay-rest", occurredAtEpochMs = 50 * day, amountMinor = 1_500_000L)
        val links: List<StatementPaymentLink> = StatementPaymentAllocation.allocate(listOf(april), listOf(rest), listOf(hand))
        assertEquals(listOf(StatementPaymentLink("stmt-apr", "pay-rest", 1_500_000L)), links)
        assertEquals(2_000_000L, StatementPaymentAllocation.paidMinor(april.totalDueMinor, 1_500_000L, listOf(hand)))
    }

    @Test
    fun detectedRepaymentOfTheHandRecordedMoneyCountsOnce(): Unit {
        val hand: HandPayment = hand(amountMinor = 500_000L, recordedAt = 45)
        val same: CardPayment = CardPayment(id = "pay-same", occurredAtEpochMs = 44 * day, amountMinor = 500_000L)
        val links: List<StatementPaymentLink> = StatementPaymentAllocation.allocate(listOf(april), listOf(same), listOf(hand))
        assertEquals(listOf(StatementPaymentLink("stmt-apr", "pay-same", 500_000L)), links)
        assertEquals(hand, StatementPaymentAllocation.matchHandPayments(listOf(same), listOf(hand))["pay-same"])
        val matched: HandPayment = hand.copy(matchedMinor = 500_000L)
        assertEquals(500_000L, StatementPaymentAllocation.paidMinor(april.totalDueMinor, 500_000L, listOf(matched)))
    }

    @Test
    fun repaymentKnownWhenRecordingOrOutsideTheWindowIsSeparateMoney(): Unit {
        val known: CardPayment = CardPayment(id = "pay-known", occurredAtEpochMs = 44 * day, amountMinor = 500_000L)
        val late: CardPayment = CardPayment(id = "pay-late", occurredAtEpochMs = 49 * day, amountMinor = 500_000L)
        val hand: HandPayment = hand(amountMinor = 500_000L, recordedAt = 45).copy(excludedTransactionIds = setOf("pay-known"))
        assertEquals(emptyMap(), StatementPaymentAllocation.matchHandPayments(listOf(known, late), listOf(hand)))
    }

    @Test
    fun oneHandRecordAbsorbsOnlyOneRepaymentAndPaidIsCapped(): Unit {
        val hand: HandPayment = hand(amountMinor = 1_500_000L, recordedAt = 45)
        val payments: List<CardPayment> = listOf(
            CardPayment(id = "pay-1", occurredAtEpochMs = 44 * day, amountMinor = 1_500_000L),
            CardPayment(id = "pay-2", occurredAtEpochMs = 46 * day, amountMinor = 1_500_000L)
        )
        val links: List<StatementPaymentLink> = StatementPaymentAllocation.allocate(listOf(april), payments, listOf(hand))
        assertEquals(listOf(1_500_000L, 500_000L), links.map { link -> link.amountMinor })
    }

    private fun hand(amountMinor: Long, recordedAt: Int): HandPayment = HandPayment(
        id = "hand-1",
        statementId = "stmt-apr",
        amountMinor = amountMinor,
        recordedAtEpochMs = recordedAt * day
    )

    @Test
    fun statusFollowsPaidAndDueDate(): Unit {
        assertEquals("PAID", StatementPaymentAllocation.statusFor(100L, 100L, dueDateEpochMs = 5L, nowEpochMs = 10L))
        assertEquals("OVERDUE", StatementPaymentAllocation.statusFor(40L, 100L, dueDateEpochMs = 5L, nowEpochMs = 10L))
        assertEquals("PARTIAL", StatementPaymentAllocation.statusFor(40L, 100L, dueDateEpochMs = 20L, nowEpochMs = 10L))
        assertEquals("OPEN", StatementPaymentAllocation.statusFor(0L, 100L, dueDateEpochMs = 20L, nowEpochMs = 10L))
    }
}
