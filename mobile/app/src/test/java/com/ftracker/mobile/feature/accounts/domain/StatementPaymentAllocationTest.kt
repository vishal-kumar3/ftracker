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
    fun statusFollowsPaidAndDueDate(): Unit {
        assertEquals("PAID", StatementPaymentAllocation.statusFor(100L, 100L, dueDateEpochMs = 5L, nowEpochMs = 10L))
        assertEquals("OVERDUE", StatementPaymentAllocation.statusFor(40L, 100L, dueDateEpochMs = 5L, nowEpochMs = 10L))
        assertEquals("PARTIAL", StatementPaymentAllocation.statusFor(40L, 100L, dueDateEpochMs = 20L, nowEpochMs = 10L))
        assertEquals("OPEN", StatementPaymentAllocation.statusFor(0L, 100L, dueDateEpochMs = 20L, nowEpochMs = 10L))
    }
}
