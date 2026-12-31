package com.ftracker.mobile.core.network

import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.LimitApproval
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate
import com.ftracker.mobile.feature.transactions.domain.TransactionOccurrenceDate
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import com.ftracker.mobile.feature.transactions.domain.saveLimitAndFile
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import kotlinx.serialization.Serializable

/** The whole edit form. Every row it saves becomes reviewed, as on the phone. */
@Serializable
data class SyncTransactionEditBody(
    val amountMinor: Long,
    val merchantName: String? = null,
    val type: String,
    val channel: String,
    val instrumentLastDigits: String? = null,
    val accountId: String? = null,
    val transferCounterpartyAccountId: String? = null,
    val note: String? = null,
    val tags: List<String> = emptyList(),
    /** Null keeps the stored category. */
    val categoryId: String? = null,
    /** Null keeps the stored time. */
    val occurredAtEpochMs: Long? = null,
    /** Remember the alert's digits as another number of [accountId]. */
    val rememberAccountDigits: Boolean = false,
    val creditLimitMinor: Long? = null,
    val updatedAtEpochMs: Long
)

@Serializable
data class SyncTransactionEditResponse(
    val id: String,
    val updatedAtEpochMs: Long,
    val counterpartyId: String?,
    /** Other rows the payee name can be applied to (`POST /payees/{id}/apply-to-similar`). */
    val similarCount: Int
)

/** Registered inside the PIN-guarded `/transactions` route. */
internal fun Route.syncSpendRoutes(context: SyncContext): Unit {
    put("/{id}") {
        val id: String = call.pathUuid()
        val body: SyncTransactionEditBody = call.receive()
        val update: TransactionCandidateUpdate = context.candidateUpdate(id, body)
        val row: TransactionEntity? = context.repository.findTransaction(id)
        if (!call.isNewerWrite(id, row?.updatedAtEpochMs, body.updatedAtEpochMs, context.clock) || row == null) {
            return@put
        }
        if (row.deletedAtEpochMs != null) {
            return@put call.respondRejected("deleted")
        }
        val limitAccountId: String? =
            if (row.isReviewed) null else context.repository.creditCardNeedingLimit(id)
        if (limitAccountId != null) {
            val limit: Long = body.creditLimitMinor
                ?: return@put call.respondRejected("credit_limit_required", accountId = limitAccountId)
            val result: LimitApproval = context.repository.saveLimitAndFile(
                accountId = limitAccountId,
                transactionId = id,
                limitMinor = limit,
                categoryId = update.categoryId,
                edit = update,
                isPossibleDuplicate = row.possibleDuplicateOfId != null
            )
            if (!call.respondLimitFailure(result, limitAccountId)) {
                return@put
            }
        } else if (!context.repository.editAndApprove(update)) {
            return@put call.respondRejected("edit_failed")
        }
        if (body.rememberAccountDigits) {
            context.rememberDigits(update.accountId, row)
        }
        val counterpartyId: String? = context.repository.counterpartyIdForTransaction(id)
        call.respond(
            HttpStatusCode.OK,
            SyncTransactionEditResponse(
                id = id,
                updatedAtEpochMs = context.repository.findTransaction(id)?.updatedAtEpochMs
                    ?: body.updatedAtEpochMs,
                counterpartyId = counterpartyId,
                similarCount = counterpartyId?.let { context.repository.countSimilarToCounterparty(it) } ?: 0
            )
        )
    }
    post("/{id}/restore") {
        val id: String = call.pathUuid()
        val body: SyncVersionBody = call.receive()
        call.writableRow(context, id, body.updatedAtEpochMs, RowState.DELETED) ?: return@post
        if (!context.repository.restoreDeleted(id)) {
            return@post call.respondRejected("restore_failed")
        }
        call.respondRowVersion(context, id)
    }
}

/** The same checks as the phone's edit form. */
private suspend fun SyncContext.candidateUpdate(
    id: String,
    body: SyncTransactionEditBody
): TransactionCandidateUpdate {
    require(body.amountMinor > 0L) { "amountMinor must be > 0" }
    val type: TransactionType = TransactionType.entries.firstOrNull { it.name == body.type }
        ?: throw IllegalArgumentException("type must be DEBIT, CREDIT, or TRANSFER")
    val channel: TransactionChannel = TransactionChannel.entries.firstOrNull { it.name == body.channel }
        ?: throw IllegalArgumentException("channel is invalid")
    val digits: String? = body.instrumentLastDigits?.trim()?.ifBlank { null }
    require(digits == null || digits.matches(Regex("^[0-9]{3,6}$"))) {
        "instrumentLastDigits must be 3 to 6 digits"
    }
    val note: String? = body.note?.trim()?.ifBlank { null }
    require(note == null || note.length <= TransactionTags.MAX_NOTE_LENGTH) {
        "note must be at most ${TransactionTags.MAX_NOTE_LENGTH} characters"
    }
    require(
        body.tags.size <= TransactionTags.MAX_TAGS &&
            body.tags.all { tag -> tag.trim().length in 1..TransactionTags.MAX_TAG_LENGTH }
    ) { "tags are invalid" }
    body.occurredAtEpochMs?.let { occurredAt ->
        require(occurredAt > 0L) { "occurredAtEpochMs must be > 0" }
        require(!TransactionOccurrenceDate.isAfterToday(occurredAt, clock.millis())) {
            "occurredAtEpochMs must not be after today"
        }
    }
    val liveIds: Set<String> = accounts.listActiveAccounts().map { account -> account.id }.toSet()
    body.accountId?.let { accountId -> require(accountId in liveIds) { "accountId not found" } }
    body.transferCounterpartyAccountId?.let { targetId ->
        require(type == TransactionType.TRANSFER) { "transferCounterpartyAccountId needs type TRANSFER" }
        require(targetId in liveIds) { "transferCounterpartyAccountId not found" }
        require(targetId != body.accountId) { "transfer accounts must differ" }
    }
    return TransactionCandidateUpdate(
        transactionId = id,
        amountMinor = body.amountMinor,
        merchantName = body.merchantName?.trim()?.ifBlank { null },
        type = type,
        channel = channel,
        instrumentLastDigits = digits,
        accountId = body.accountId,
        transferCounterpartyAccountId = body.transferCounterpartyAccountId,
        note = note,
        tags = TransactionTags.normalize(body.tags),
        categoryId = validCategoryId(body.categoryId),
        occurredAtEpochMs = body.occurredAtEpochMs
    )
}

private suspend fun SyncContext.rememberDigits(accountId: String?, before: TransactionEntity): Unit {
    val account: AccountEntity = accounts.listActiveAccounts().firstOrNull { it.id == accountId } ?: return
    val bankCode: String = before.sourceBankCode ?: account.bankCode ?: return
    val digits: String = before.instrumentLastDigits?.takeIf { it.isNotBlank() } ?: return
    accounts.addIssuerAlias(account.id, bankCode, digits)
}
