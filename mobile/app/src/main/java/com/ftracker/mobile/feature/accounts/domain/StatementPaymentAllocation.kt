package com.ftracker.mobile.feature.accounts.domain

data class StatementSlot(
    val id: String,
    val effectiveDateEpochMs: Long,
    val dueDateEpochMs: Long,
    val totalDueMinor: Long
)

data class CardPayment(
    val id: String,
    val occurredAtEpochMs: Long,
    val amountMinor: Long
)

data class StatementPaymentLink(
    val statementId: String,
    val transactionId: String,
    val amountMinor: Long
)

/**
 * Replays a card's repayments in time order. Each one pays the latest statement generated on or before
 * the payment that still has something outstanding. Excess stays unlinked as card credit (the next
 * statement's total already nets it), so a replay of the same inputs always gives the same links.
 */
object StatementPaymentAllocation {
    fun allocate(statements: List<StatementSlot>, payments: List<CardPayment>): List<StatementPaymentLink> {
        val newestFirst: List<StatementSlot> = statements.sortedWith(
            compareByDescending<StatementSlot> { slot -> slot.effectiveDateEpochMs }
                .thenByDescending { slot -> slot.dueDateEpochMs }
                .thenBy { slot -> slot.id }
        )
        val paidById: MutableMap<String, Long> = mutableMapOf()
        val links: MutableList<StatementPaymentLink> = mutableListOf()
        payments.sortedWith(compareBy<CardPayment> { payment -> payment.occurredAtEpochMs }.thenBy { payment -> payment.id })
            .filter { payment -> payment.amountMinor > 0L }
            .forEach { payment ->
                val target: StatementSlot = newestFirst.firstOrNull { slot ->
                    slot.effectiveDateEpochMs <= payment.occurredAtEpochMs &&
                        (paidById[slot.id] ?: 0L) < slot.totalDueMinor
                } ?: return@forEach
                val outstanding: Long = target.totalDueMinor - (paidById[target.id] ?: 0L)
                val amountMinor: Long = minOf(payment.amountMinor, outstanding)
                paidById[target.id] = (paidById[target.id] ?: 0L) + amountMinor
                links.add(StatementPaymentLink(statementId = target.id, transactionId = payment.id, amountMinor = amountMinor))
            }
        return links
    }

    fun statusFor(paidMinor: Long, totalDueMinor: Long, dueDateEpochMs: Long, nowEpochMs: Long): String {
        return when {
            paidMinor >= totalDueMinor -> "PAID"
            dueDateEpochMs < nowEpochMs -> "OVERDUE"
            paidMinor > 0L -> "PARTIAL"
            else -> "OPEN"
        }
    }
}
