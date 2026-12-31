package com.ftracker.mobile.core.network

import com.ftracker.mobile.core.transactions.RegexTransactionParser
import com.ftracker.mobile.core.transactions.SenderRegistry
import com.ftracker.mobile.core.transactions.TeachSpan
import com.ftracker.mobile.core.transactions.TeachToken
import com.ftracker.mobile.core.transactions.TemplateSlot
import com.ftracker.mobile.core.transactions.UserTemplateMatcher
import com.ftracker.mobile.feature.notifications.domain.InboxAlertWords
import com.ftracker.mobile.feature.notifications.domain.InboxVisibleItems
import com.ftracker.mobile.feature.transactions.domain.TeachOutcome
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.domain.UnmatchedTeachAlert
import com.ftracker.mobile.feature.transactions.domain.teachAndFindFiled
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable

@Serializable
data class SyncTeachTokenResponse(val start: Int, val end: Int, val text: String)

@Serializable
data class SyncUnreadableAlertResponse(
    val alertId: String,
    val sourcePackage: String,
    val title: String,
    val text: String,
    val postedAtEpochMs: Long,
    val sourceBankCode: String?,
    val isTeachable: Boolean,
    /** Why teaching is off: `foreign_amount`, `not_teachable`, or null. */
    val blockedReason: String?,
    /** Text the teach spans index into (normalized). Null when not teachable. */
    val teachText: String?,
    val tokens: List<SyncTeachTokenResponse>,
    val suggestedAmountIndex: Int?,
    val suggestedDirection: String?,
    /** The word in [tokens] that says which way the money went, for a one-tap approve. */
    val suggestedDirectionIndex: Int? = null
)

@Serializable
data class SyncUnreadableAlertsResponse(val items: List<SyncUnreadableAlertResponse>)

@Serializable
data class SyncTeachSpanBody(val start: Int, val end: Int, val slot: String)

@Serializable
data class SyncTeachBody(
    val spans: List<SyncTeachSpanBody>,
    /** True files the new spend like the Inbox card; false only saves the format like the teach screen. */
    val approve: Boolean = true
)

@Serializable
data class SyncTeachResponse(
    /** `approved`, `saved`, or `credit_limit_required`. */
    val status: String,
    val transactionId: String?,
    val accountId: String? = null
)

@Serializable
data class SyncTeachSampleResponse(val sample: String)

@Serializable
data class SyncReparseResponse(val reparsed: Int)

internal fun Route.syncAlertRoutes(context: SyncContext): Unit {
    route("/alerts") {
        install(createSyncPinPlugin(context.pin))
        get {
            val alerts: List<SyncUnreadableAlertResponse> = context.unreadableItems().map { item ->
                context.unreadableResponse(item)
            }
            call.respond(HttpStatusCode.OK, SyncUnreadableAlertsResponse(alerts))
        }
        post("/{id}/teach") {
            val alertId: String = call.pathUuid()
            val body: SyncTeachBody = call.receive()
            val alert: UnmatchedTeachAlert = context.repository.unmatchedAlertForTeach(alertId)
                ?: return@post call.respondNotFound()
            val spans: List<TeachSpan> = teachSpans(body.spans, alert.normalizedText)
            if (!body.approve) {
                if (!context.repository.teachUnmatchedAlert(alertId, spans)) {
                    return@post call.respondRejected("teach_failed")
                }
                return@post call.respond(HttpStatusCode.OK, SyncTeachResponse("saved", null))
            }
            val response: SyncTeachResponse =
                when (val outcome: TeachOutcome = context.repository.teachAndFindFiled(alertId, spans)) {
                    TeachOutcome.Failed -> return@post call.respondRejected("teach_failed")
                    is TeachOutcome.Saved -> SyncTeachResponse("saved", outcome.transactionId)
                    is TeachOutcome.ReadyToApprove -> {
                        val accountId: String? = context.repository.creditCardNeedingLimit(outcome.transactionId)
                        if (accountId != null) {
                            SyncTeachResponse("credit_limit_required", outcome.transactionId, accountId)
                        } else if (context.repository.approve(outcome.transactionId, null)) {
                            SyncTeachResponse("approved", outcome.transactionId)
                        } else {
                            SyncTeachResponse("saved", outcome.transactionId)
                        }
                    }
                }
            call.respond(HttpStatusCode.OK, response)
        }
        post("/{id}/sample") {
            val alertId: String = call.pathUuid()
            val body: SyncTeachBody = call.receive()
            val alert: UnmatchedTeachAlert = context.repository.unmatchedAlertForTeach(alertId)
                ?: return@post call.respondNotFound()
            val template: String = UserTemplateMatcher.buildTemplate(
                alert.normalizedText, teachSpans(body.spans, alert.normalizedText)
            ) ?: return@post call.respondRejected("need_amount_and_direction")
            val sample: String = UserTemplateMatcher.syntheticSample(template, alert.sender)
                ?: return@post call.respondRejected("sample_refused")
            call.respond(HttpStatusCode.OK, SyncTeachSampleResponse(sample))
        }
        post("/{id}/dismiss") {
            val alertId: String = call.pathUuid()
            if (context.unreadableItems().none { item -> item.alertId == alertId }) {
                return@post call.respondNotFound()
            }
            if (!context.repository.dismiss(alertId)) {
                return@post call.respondNotFound()
            }
            call.respond(HttpStatusCode.NoContent)
        }
        post("/{id}/restore") {
            val alertId: String = call.pathUuid()
            if (!context.repository.undismiss(alertId)) {
                return@post call.respondNotFound()
            }
            call.respond(HttpStatusCode.NoContent)
        }
        post("/reparse") {
            call.respond(HttpStatusCode.OK, SyncReparseResponse(context.repository.reparseUnmatchedAlerts()))
        }
    }
}

private suspend fun SyncContext.unreadableItems(): List<TransactionInboxItem> =
    InboxVisibleItems.from(repository.observeInbox().first()).filter { item -> !item.hasParsedTransaction }

private suspend fun SyncContext.unreadableResponse(item: TransactionInboxItem): SyncUnreadableAlertResponse {
    val alert: UnmatchedTeachAlert? = repository.unmatchedAlertForTeach(item.alertId)
    val isForeign: Boolean = alert != null && RegexTransactionParser.hasOnlyForeignAmount(alert.normalizedText)
    val teachText: String? = alert?.normalizedText?.takeIf { !isForeign }
    val tokens: List<TeachToken> = teachText?.let { UserTemplateMatcher.tokenize(it) }.orEmpty()
    return SyncUnreadableAlertResponse(
        alertId = item.alertId,
        sourcePackage = item.sourcePackage,
        title = item.title,
        text = item.text,
        postedAtEpochMs = item.postedAtEpochMs,
        sourceBankCode = item.sourceBankCode ?: SenderRegistry.resolve(item.title, item.sourcePackage)?.bankCode,
        isTeachable = teachText != null,
        blockedReason = when {
            isForeign -> "foreign_amount"
            alert == null -> "not_teachable"
            else -> null
        },
        teachText = teachText,
        tokens = tokens.map { token -> SyncTeachTokenResponse(token.start, token.end, token.text) },
        suggestedAmountIndex = InboxAlertWords.guessAmountIndex(tokens),
        suggestedDirection = InboxAlertWords.guessDirection(tokens)?.name,
        suggestedDirectionIndex = InboxAlertWords.guessDirection(tokens)
            ?.let { direction -> InboxAlertWords.directionIndex(tokens, direction) }
    )
}

private fun teachSpans(spans: List<SyncTeachSpanBody>, text: String): List<TeachSpan> = spans.map { span ->
    val slot: TemplateSlot = TemplateSlot.entries.firstOrNull { it.name == span.slot }
        ?: throw IllegalArgumentException("slot must be one of ${TemplateSlot.entries.joinToString()}")
    require(span.start >= 0 && span.end <= text.length && span.start < span.end) { "span is out of range" }
    TeachSpan(span.start, span.end, slot)
}
