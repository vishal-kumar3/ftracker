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

/** An amount the user recorded by hand against one statement. */
data class HandPayment(
    val id: String,
    val statementId: String,
    val amountMinor: Long,
    val recordedAtEpochMs: Long,
    val excludedTransactionIds: Set<String> = emptySet(),
    val matchedMinor: Long = 0L
)

/**
 * Replays a card's repayments in time order. Each one pays the latest statement generated on or before
 * the payment that still has something outstanding. Excess stays unlinked as card credit (the next
 * statement's total already nets it), so a replay of the same inputs always gives the same links.
 *
 * Hand records reserve their share of a statement. A detected repayment of the same amount around the
 * same time is the same money: it takes that reservation instead of counting a second time.
 */
object StatementPaymentAllocation {
    private const val DAY_MS: Long = 86_400_000L
    private const val SAME_AMOUNT_TOLERANCE_MINOR: Long = 100L
    private const val MATCH_DAYS_BEFORE_RECORD: Long = 7L
    private const val MATCH_DAYS_AFTER_RECORD: Long = 3L

    /** Payment id → the hand record it is the same money as. */
    fun matchHandPayments(payments: List<CardPayment>, hands: List<HandPayment>): Map<String, HandPayment> {
        val matched: MutableMap<String, HandPayment> = mutableMapOf()
        hands.sortedWith(compareBy<HandPayment> { hand -> hand.recordedAtEpochMs }.thenBy { hand -> hand.id })
            .forEach { hand ->
                val window: LongRange = (hand.recordedAtEpochMs - MATCH_DAYS_BEFORE_RECORD * DAY_MS)..
                    (hand.recordedAtEpochMs + MATCH_DAYS_AFTER_RECORD * DAY_MS)
                payments.filter { payment ->
                    payment.id !in matched && payment.id !in hand.excludedTransactionIds &&
                        payment.occurredAtEpochMs in window &&
                        kotlin.math.abs(payment.amountMinor - hand.amountMinor) < SAME_AMOUNT_TOLERANCE_MINOR
                }.minWithOrNull(
                    compareBy<CardPayment> { payment -> kotlin.math.abs(payment.amountMinor - hand.amountMinor) }
                        .thenBy { payment -> kotlin.math.abs(payment.occurredAtEpochMs - hand.recordedAtEpochMs) }
                        .thenBy { payment -> payment.id }
                )?.let { payment -> matched[payment.id] = hand }
            }
        return matched
    }

    /** What a statement has been paid: linked repayments plus the part of hand records no repayment covers. */
    fun paidMinor(totalDueMinor: Long, linkedMinor: Long, hands: List<HandPayment>): Long {
        return minOf(totalDueMinor, linkedMinor + hands.sumOf { hand -> hand.amountMinor - hand.matchedMinor })
    }

    fun allocate(
        statements: List<StatementSlot>,
        payments: List<CardPayment>,
        hands: List<HandPayment> = emptyList()
    ): List<StatementPaymentLink> {
        val newestFirst: List<StatementSlot> = statements.sortedWith(
            compareByDescending<StatementSlot> { slot -> slot.effectiveDateEpochMs }
                .thenByDescending { slot -> slot.dueDateEpochMs }
                .thenBy { slot -> slot.id }
        )
        val slotIds: Set<String> = statements.map { slot -> slot.id }.toSet()
        val activeHands: List<HandPayment> = hands.filter { hand -> hand.statementId in slotIds }
        val ordered: List<CardPayment> = payments
            .filter { payment -> payment.amountMinor > 0L }
            .sortedWith(compareBy<CardPayment> { payment -> payment.occurredAtEpochMs }.thenBy { payment -> payment.id })
        val matched: Map<String, HandPayment> = matchHandPayments(ordered, activeHands)
        val paidById: MutableMap<String, Long> = activeHands.groupBy { hand -> hand.statementId }
            .mapValues { (_, rows) -> rows.sumOf { hand -> hand.amountMinor } }
            .toMutableMap()
        val links: MutableMap<Pair<String, String>, Long> = linkedMapOf()
        ordered.forEach { payment ->
            var remainingMinor: Long = payment.amountMinor
            matched[payment.id]?.let { hand ->
                val coveredMinor: Long = minOf(remainingMinor, hand.amountMinor)
                links[hand.statementId to payment.id] = coveredMinor
                remainingMinor -= coveredMinor
            }
            if (remainingMinor <= 0L) {
                return@forEach
            }
            val target: StatementSlot = newestFirst.firstOrNull { slot ->
                slot.effectiveDateEpochMs <= payment.occurredAtEpochMs &&
                    (paidById[slot.id] ?: 0L) < slot.totalDueMinor
            } ?: return@forEach
            val amountMinor: Long = minOf(remainingMinor, target.totalDueMinor - (paidById[target.id] ?: 0L))
            paidById[target.id] = (paidById[target.id] ?: 0L) + amountMinor
            val key: Pair<String, String> = target.id to payment.id
            links[key] = (links[key] ?: 0L) + amountMinor
        }
        return links.map { (key, amountMinor) ->
            StatementPaymentLink(statementId = key.first, transactionId = key.second, amountMinor = amountMinor)
        }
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
