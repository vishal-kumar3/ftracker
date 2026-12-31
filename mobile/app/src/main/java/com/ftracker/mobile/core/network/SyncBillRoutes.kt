package com.ftracker.mobile.core.network

import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.domain.StatementPaymentUpdate
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable

@Serializable
data class SyncRecordPaymentBody(val amountMinor: Long, val updatedAtEpochMs: Long)

/** What the statement held before; send it back to `restore-payment` to undo. */
@Serializable
data class SyncPreviousPayment(
    val paidMinor: Long,
    val status: String,
    val updatedAtEpochMs: Long,
    val handPaymentId: String? = null
)

@Serializable
data class SyncPaymentResponse(val id: String, val updatedAtEpochMs: Long, val previous: SyncPreviousPayment)

@Serializable
data class SyncRestorePaymentBody(val previous: SyncPreviousPayment, val updatedAtEpochMs: Long)

/** Registered inside the PIN-guarded `/statements` route. */
internal fun Route.syncBillRoutes(context: SyncContext): Unit {
    post("/{id}/record-payment") {
        val body: SyncRecordPaymentBody = call.receive()
        val statement: CardStatementEntity = call.writableStatement(context, body.updatedAtEpochMs) ?: return@post
        val outstanding: Long = statement.totalDueMinor - statement.paidMinor
        if (outstanding <= 0L) {
            return@post call.respondRejected("already_paid")
        }
        require(body.amountMinor in 1L..outstanding) { "amountMinor must be 1..$outstanding" }
        val previous: StatementPaymentUpdate = context.accounts.recordStatementPayment(statement.id, body.amountMinor)
            ?: return@post call.respondRejected("payment_failed")
        call.respondPayment(context, previous)
    }
    post("/{id}/mark-paid") {
        val body: SyncVersionBody = call.receive()
        val statement: CardStatementEntity = call.writableStatement(context, body.updatedAtEpochMs) ?: return@post
        if (statement.paidMinor >= statement.totalDueMinor) {
            return@post call.respondRejected("already_paid")
        }
        val previous: StatementPaymentUpdate = context.accounts.markStatementPaid(statement.id)
            ?: return@post call.respondRejected("payment_failed")
        call.respondPayment(context, previous)
    }
    post("/{id}/reopen") {
        val body: SyncVersionBody = call.receive()
        val statement: CardStatementEntity = call.writableStatement(context, body.updatedAtEpochMs) ?: return@post
        context.accounts.reopenStatement(statement.id)
        val updatedAt: Long = context.statement(statement.id)?.updatedAtEpochMs ?: body.updatedAtEpochMs
        call.respond(HttpStatusCode.OK, SyncMutationResponse(statement.id, updatedAt))
    }
    post("/{id}/restore-payment") {
        val body: SyncRestorePaymentBody = call.receive()
        val previous: SyncPreviousPayment = body.previous
        require(previous.status in setOf("OPEN", "PARTIAL", "OVERDUE", "PAID")) { "status is invalid" }
        val statement: CardStatementEntity = call.writableStatement(context, body.updatedAtEpochMs) ?: return@post
        require(previous.paidMinor >= 0L) { "paidMinor must be >= 0" }
        val handPaymentId: String? = previous.handPaymentId
        if (handPaymentId != null && context.accounts.observeHandPayments().first()
                .none { it.id == handPaymentId && it.statementId == statement.id }
        ) {
            return@post call.respondRejected("unknown_hand_payment")
        }
        context.accounts.restoreStatementPayment(
            StatementPaymentUpdate(
                statementId = statement.id,
                paidMinor = previous.paidMinor,
                status = previous.status,
                updatedAtEpochMs = previous.updatedAtEpochMs,
                handPaymentId = handPaymentId
            )
        )
        val updatedAt: Long = context.statement(statement.id)?.updatedAtEpochMs ?: body.updatedAtEpochMs
        call.respond(HttpStatusCode.OK, SyncMutationResponse(statement.id, updatedAt))
    }
}

private suspend fun SyncContext.statement(id: String): CardStatementEntity? =
    accounts.observeStatements().first().firstOrNull { it.id == id && it.deletedAtEpochMs == null }

private suspend fun ApplicationCall.writableStatement(
    context: SyncContext,
    updatedAtEpochMs: Long
): CardStatementEntity? {
    val id: String = pathUuid()
    val statement: CardStatementEntity? = context.statement(id)
    if (!isNewerWrite(id, statement?.updatedAtEpochMs, updatedAtEpochMs, context.clock)) {
        return null
    }
    return statement
}

private suspend fun ApplicationCall.respondPayment(context: SyncContext, previous: StatementPaymentUpdate): Unit {
    respond(
        HttpStatusCode.OK,
        SyncPaymentResponse(
            id = previous.statementId,
            updatedAtEpochMs = context.statement(previous.statementId)?.updatedAtEpochMs ?: context.clock.millis(),
            previous = SyncPreviousPayment(
                previous.paidMinor, previous.status, previous.updatedAtEpochMs, previous.handPaymentId
            )
        )
    )
}
