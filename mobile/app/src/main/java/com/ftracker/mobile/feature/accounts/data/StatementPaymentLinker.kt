package com.ftracker.mobile.feature.accounts.data

import androidx.room.withTransaction
import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.feature.accounts.data.local.AccountDao
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.data.local.StatementHandPaymentEntity
import com.ftracker.mobile.feature.accounts.data.local.StatementPaymentEntity
import com.ftracker.mobile.feature.accounts.domain.CardPayment
import com.ftracker.mobile.feature.accounts.domain.HandPayment
import com.ftracker.mobile.feature.accounts.domain.StatementPaymentAllocation
import com.ftracker.mobile.feature.accounts.domain.StatementPaymentLink
import com.ftracker.mobile.feature.accounts.domain.StatementSlot
import com.ftracker.mobile.feature.transactions.data.local.TransactionInboxDao
import java.time.Clock

/**
 * Derives statement `paidMinor` / status from `statement_payments` plus hand-recorded amounts. A statement
 * whose stored paid amount differs from that was set by hand (mark paid, reopen, a web edit, or a pre-v19
 * value): it still takes its share of repayments, but its paid amount and status are left as the user set them.
 */
class StatementPaymentLinker(
    private val database: FtrackerDatabase,
    private val accountDao: AccountDao = database.accountDao(),
    private val transactionDao: TransactionInboxDao = database.transactionInboxDao(),
    private val clock: Clock = Clock.systemUTC()
) {
    suspend fun reallocateCards(accountIds: Collection<String?>): Unit {
        accountIds.filterNotNull().distinct().forEach { accountId -> reallocateCard(accountId) }
    }

    suspend fun reallocateCard(accountId: String): Unit {
        database.withTransaction {
            val statements: List<CardStatementEntity> = accountDao.listActiveStatementsForAccount(accountId)
            val linkedById: Map<String, Long> = linkedSums(accountDao.listStatementPaymentsForAccount(accountId))
            val handRows: List<StatementHandPaymentEntity> = accountDao.listHandPaymentsForAccount(accountId)
            val storedHands: Map<String, List<HandPayment>> = handRows.map { row -> row.toDomain() }
                .groupBy { hand -> hand.statementId }
            val auto: List<CardStatementEntity> = statements.filter { statement ->
                statement.paidMinor == StatementPaymentAllocation.paidMinor(
                    totalDueMinor = statement.totalDueMinor,
                    linkedMinor = linkedById[statement.id] ?: 0L,
                    hands = storedHands[statement.id].orEmpty()
                )
            }
            val payments: List<CardPayment> = if (statements.isEmpty()) {
                emptyList()
            } else {
                transactionDao.listCardPayments(accountId)
            }
            val links: List<StatementPaymentLink> = StatementPaymentAllocation.allocate(
                statements = statements.map { statement ->
                    StatementSlot(
                        id = statement.id,
                        effectiveDateEpochMs = statement.statementDateEpochMs ?: statement.createdAtEpochMs,
                        dueDateEpochMs = statement.dueDateEpochMs,
                        totalDueMinor = statement.totalDueMinor
                    )
                },
                payments = payments,
                hands = storedHands.values.flatten()
            )
            val activeIds: Set<String> = statements.map { statement -> statement.id }.toSet()
            val matchedByHandId: Map<String, Long> = StatementPaymentAllocation.matchHandPayments(
                payments = payments.filter { payment -> payment.amountMinor > 0L },
                hands = storedHands.values.flatten().filter { hand -> hand.statementId in activeIds }
            ).entries.associate { (paymentId, hand) ->
                hand.id to minOf(hand.amountMinor, payments.first { payment -> payment.id == paymentId }.amountMinor)
            }
            val hands: Map<String, List<HandPayment>> = handRows.map { row ->
                val updated: StatementHandPaymentEntity = row.copy(matchedMinor = matchedByHandId[row.id] ?: 0L)
                if (updated != row) {
                    accountDao.upsertHandPayment(updated)
                }
                updated.toDomain()
            }.groupBy { hand -> hand.statementId }
            accountDao.deleteStatementPaymentsForAccount(accountId)
            accountDao.insertStatementPayments(
                links.map { link ->
                    StatementPaymentEntity(
                        statementId = link.statementId,
                        transactionId = link.transactionId,
                        amountMinor = link.amountMinor
                    )
                }
            )
            val paidById: Map<String, Long> = links.groupBy { link -> link.statementId }
                .mapValues { (_, rows) -> rows.sumOf { link -> link.amountMinor } }
            val nowEpochMs: Long = clock.millis()
            auto.forEach { statement ->
                val paidMinor: Long = StatementPaymentAllocation.paidMinor(
                    totalDueMinor = statement.totalDueMinor,
                    linkedMinor = paidById[statement.id] ?: 0L,
                    hands = hands[statement.id].orEmpty()
                )
                val status: String = StatementPaymentAllocation.statusFor(
                    paidMinor = paidMinor,
                    totalDueMinor = statement.totalDueMinor,
                    dueDateEpochMs = statement.dueDateEpochMs,
                    nowEpochMs = nowEpochMs
                )
                if (paidMinor != statement.paidMinor || status != statement.status) {
                    accountDao.updateStatementPayment(
                        id = statement.id,
                        paidMinor = paidMinor,
                        status = status,
                        updatedAt = maxOf(nowEpochMs, statement.updatedAtEpochMs + 1)
                    )
                }
            }
        }
    }

    suspend fun linkedSum(statementId: String): Long {
        return accountDao.sumStatementPayments(statementId)
    }

    private fun linkedSums(rows: List<StatementPaymentEntity>): Map<String, Long> {
        return rows.groupBy { row -> row.statementId }
            .mapValues { (_, links) -> links.sumOf { link -> link.amountMinor } }
    }
}
