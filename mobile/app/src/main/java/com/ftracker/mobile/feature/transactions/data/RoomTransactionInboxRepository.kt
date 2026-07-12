package com.ftracker.mobile.feature.transactions.data

import androidx.room.withTransaction
import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.core.transactions.TransactionAlertInput
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionParseResult
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.transactions.data.local.CapturedAlertEntity
import com.ftracker.mobile.feature.transactions.data.local.CapturedAlertWithTransaction
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionInboxDao
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Clock
import java.util.UUID

class RoomTransactionInboxRepository(
    private val database: FtrackerDatabase,
    private val dao: TransactionInboxDao = database.transactionInboxDao(),
    private val clock: Clock = Clock.systemUTC()
) : TransactionInboxRepository {
    override fun observeInbox(): Flow<List<TransactionInboxItem>> {
        return dao.observeInbox().map { rows -> rows.map { row -> mapInboxItem(row) } }
    }

    override suspend fun capture(input: TransactionAlertInput, result: TransactionParseResult): Unit {
        if (!result.isFinancialCandidate) {
            return
        }
        val nowEpochMs: Long = clock.millis()
        val fingerprint: String = createFingerprint(
            sourcePackage = input.sourcePackage,
            notificationKey = input.sourceId,
            title = input.title,
            text = input.text
        )
        database.withTransaction {
            val insertResult: Long = dao.insertAlert(
                CapturedAlertEntity(
                    id = UUID.randomUUID().toString(),
                    fingerprint = fingerprint,
                    notificationKey = input.sourceId,
                    sourcePackage = input.sourcePackage,
                    title = input.title,
                    text = input.text,
                    normalizedText = result.normalizedText,
                    postedAtEpochMs = input.postedAtEpochMs,
                    firstSeenAtEpochMs = nowEpochMs,
                    lastSeenAtEpochMs = nowEpochMs,
                    parserVersion = PARSER_VERSION,
                    hasParsedTransaction = result.transaction != null
                )
            )
            if (insertResult == CONFLICT_IGNORED) {
                dao.updateLastSeen(fingerprint = fingerprint, seenAt = nowEpochMs)
                return@withTransaction
            }
            val alert: CapturedAlertEntity = dao.findAlertByFingerprint(fingerprint)
                ?: return@withTransaction
            val parsedTransaction = result.transaction ?: return@withTransaction
            val duplicateId: String? = findPossibleDuplicateId(
                reference = parsedTransaction.reference,
                type = parsedTransaction.type.name,
                amountMinor = parsedTransaction.amountMinor,
                occurredAtEpochMs = input.postedAtEpochMs
            )
            dao.insertTransaction(
                TransactionEntity(
                    id = UUID.randomUUID().toString(),
                    sourceAlertId = alert.id,
                    sourceBankCode = parsedTransaction.sourceBankCode,
                    type = parsedTransaction.type.name,
                    amountMinor = parsedTransaction.amountMinor,
                    currencyCode = parsedTransaction.currencyCode,
                    channel = parsedTransaction.channel.name,
                    instrumentType = parsedTransaction.instrument.type.name,
                    instrumentLastDigits = parsedTransaction.instrument.lastDigits,
                    merchantName = parsedTransaction.merchantName,
                    reference = parsedTransaction.reference,
                    availableBalanceMinor = parsedTransaction.availableBalanceMinor,
                    confidence = parsedTransaction.confidence,
                    occurredAtEpochMs = input.postedAtEpochMs,
                    createdAtEpochMs = nowEpochMs,
                    updatedAtEpochMs = nowEpochMs,
                    deletedAtEpochMs = null,
                    isReviewed = false,
                    possibleDuplicateOfId = duplicateId
                )
            )
        }
    }

    override suspend fun approve(transactionId: String): Unit {
        dao.approve(id = transactionId, updatedAt = clock.millis())
    }

    override suspend fun editAndApprove(update: TransactionCandidateUpdate): Unit {
        dao.editAndApprove(
            id = update.transactionId,
            amountMinor = update.amountMinor,
            merchantName = update.merchantName,
            type = update.type.name,
            channel = update.channel.name,
            instrumentLastDigits = update.instrumentLastDigits,
            updatedAt = clock.millis()
        )
    }

    override suspend fun reject(transactionId: String): Unit {
        val deletedAt: Long = clock.millis()
        dao.reject(id = transactionId, deletedAt = deletedAt)
    }

    private suspend fun findPossibleDuplicateId(
        reference: String?,
        type: String,
        amountMinor: Long,
        occurredAtEpochMs: Long
    ): String? {
        if (!reference.isNullOrBlank()) {
            val exactMatch: TransactionEntity? = dao.findByReference(reference = reference, type = type)
            if (exactMatch != null) {
                return exactMatch.id
            }
        }
        val fuzzyMatch: TransactionEntity? = dao.findPossibleDuplicate(
            amountMinor = amountMinor,
            type = type,
            fromEpochMs = occurredAtEpochMs - DUPLICATE_WINDOW_MS,
            toEpochMs = occurredAtEpochMs + DUPLICATE_WINDOW_MS
        )
        return fuzzyMatch?.id
    }

    private fun mapInboxItem(row: CapturedAlertWithTransaction): TransactionInboxItem {
        val transaction: TransactionEntity? = row.transaction?.takeIf { entity ->
            entity.deletedAtEpochMs == null
        }
        return TransactionInboxItem(
            alertId = row.alert.id,
            transactionId = transaction?.id,
            sourcePackage = row.alert.sourcePackage,
            title = row.alert.title,
            text = row.alert.text,
            postedAtEpochMs = row.alert.postedAtEpochMs,
            sourceBankCode = transaction?.sourceBankCode,
            type = transaction?.type?.let { value -> TransactionType.valueOf(value) },
            amountMinor = transaction?.amountMinor,
            currencyCode = transaction?.currencyCode,
            channel = transaction?.channel?.let { value -> TransactionChannel.valueOf(value) },
            instrumentLastDigits = transaction?.instrumentLastDigits,
            merchantName = transaction?.merchantName,
            reference = transaction?.reference,
            confidence = transaction?.confidence,
            isReviewed = transaction?.isReviewed == true,
            isPossibleDuplicate = transaction?.possibleDuplicateOfId != null,
            hasParsedTransaction = row.alert.hasParsedTransaction && transaction != null
        )
    }

    private fun createFingerprint(
        sourcePackage: String,
        notificationKey: String,
        title: String,
        text: String
    ): String {
        val payload: String = listOf(sourcePackage, notificationKey, title, text)
            .joinToString(separator = "\u0000")
        val digest: ByteArray = MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
    }

    companion object {
        const val PARSER_VERSION: Int = 1
        private const val CONFLICT_IGNORED: Long = -1L
        private const val DUPLICATE_WINDOW_MS: Long = 120_000L
    }
}
