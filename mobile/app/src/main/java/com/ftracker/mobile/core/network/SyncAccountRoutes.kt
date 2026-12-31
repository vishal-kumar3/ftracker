package com.ftracker.mobile.core.network

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.AccountIdentifierEntity
import com.ftracker.mobile.feature.accounts.data.local.UtilizationTarget
import com.ftracker.mobile.feature.accounts.domain.AccountApproval
import com.ftracker.mobile.feature.accounts.domain.AccountStatementDay
import com.ftracker.mobile.feature.accounts.domain.BankCodes
import com.ftracker.mobile.feature.accounts.domain.CardMergeResult
import com.ftracker.mobile.feature.accounts.domain.saveAccount
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import kotlinx.serialization.Serializable

/** The phone's full account edit; every field is sent. `utilizationTargetPercent` null keeps the stored one. */
@Serializable
data class SyncAccountDetailsBody(
    val displayName: String,
    val kind: String,
    val bankCode: String,
    val lastDigits: String,
    val creditLimitMinor: Long?,
    val rewardBaseBps: Int?,
    val isArchived: Boolean,
    val isApproved: Boolean,
    val statementDay: Int?,
    val colorHex: String?,
    val utilizationTargetPercent: Int? = null,
    val updatedAtEpochMs: Long
)

@Serializable
data class SyncMergeCardBody(val targetId: String, val updatedAtEpochMs: Long)

@Serializable
data class SyncAccountIdentifierResponse(
    val id: String,
    val bankCode: String,
    val digits: String,
    val source: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

@Serializable
data class SyncAccountIdentifiersResponse(val items: List<SyncAccountIdentifierResponse>)

@Serializable
data class SyncAddIdentifierBody(val bankCode: String, val digits: String)

@Serializable
data class SyncOwnAccountBody(val isOwn: Boolean, val updatedAtEpochMs: Long)

@Serializable
data class SyncUtilizationTargetBody(val percent: Int, val updatedAtEpochMs: Long)

/** Registered inside the PIN-guarded `/accounts` route. */
internal fun Route.syncAccountRoutes(context: SyncContext): Unit {
    put("/{id}/details") {
        val body: SyncAccountDetailsBody = call.receive()
        validateDetails(body)
        val account: AccountEntity = call.writableAccount(context, body.updatedAtEpochMs) ?: return@put
        val applied: Boolean = context.accounts.saveAccount(
            accountId = account.id,
            displayName = body.displayName.trim(),
            kind = body.kind,
            bankCode = body.bankCode.trim().uppercase(),
            lastDigits = body.lastDigits.trim(),
            creditLimitMinor = body.creditLimitMinor,
            rewardBaseBps = body.rewardBaseBps,
            isArchived = body.isArchived,
            isApproved = body.isApproved,
            statementDay = body.statementDay,
            colorHex = body.colorHex,
            utilizationTargetPercent = body.utilizationTargetPercent
        )
        if (!applied) {
            return@put call.respondRejected("identity_conflict")
        }
        call.respondAccountVersion(context, account.id)
    }
    post("/{id}/merge-into") {
        val body: SyncMergeCardBody = call.receive()
        requireValidUuid(body.targetId)
        val source: AccountEntity = call.writableAccount(context, body.updatedAtEpochMs) ?: return@post
        when (val result: CardMergeResult = context.accounts.mergeCard(source.id, body.targetId)) {
            CardMergeResult.Merged -> call.respondAccountVersion(context, body.targetId)
            CardMergeResult.Ineligible -> call.respondRejected("merge_unavailable")
            is CardMergeResult.Overlap ->
                call.respondRejected("statement_overlap", periodEndEpochMs = result.periodEndEpochMs)
        }
    }
    get("/{id}/identifiers") {
        call.respondIdentifiers(context, call.pathUuid(), HttpStatusCode.OK)
    }
    post("/{id}/identifiers") {
        val id: String = call.pathUuid()
        val body: SyncAddIdentifierBody = call.receive()
        require(BankCodes.isKnown(body.bankCode)) { "bankCode is not a known bank" }
        require(body.digits.trim().matches(Regex("""\d{3,4}"""))) { "digits must be 3 or 4 digits" }
        if (!context.accounts.addIssuerAlias(id, body.bankCode, body.digits)) {
            return@post call.respondRejected("alias_not_added")
        }
        call.respondIdentifiers(context, id, HttpStatusCode.Created)
    }
    delete("/{id}/identifiers/{identifierId}") {
        val id: String = call.pathUuid()
        val identifierId: String = call.pathUuid("identifierId")
        val body: SyncVersionBody = call.receive()
        val row: AccountIdentifierEntity? =
            context.accounts.listIdentifiers(id).firstOrNull { it.id == identifierId }
        if (!call.isNewerWrite(identifierId, row?.updatedAtEpochMs, body.updatedAtEpochMs, context.clock)) {
            return@delete
        }
        if (!context.accounts.softDeleteIdentifier(identifierId)) {
            return@delete call.respondNotFound()
        }
        call.respond(HttpStatusCode.NoContent)
    }
    post("/{id}/identifiers/{identifierId}/restore") {
        val id: String = call.pathUuid()
        if (!context.accounts.restoreIdentifier(call.pathUuid("identifierId"))) {
            return@post call.respondNotFound()
        }
        call.respondIdentifiers(context, id, HttpStatusCode.OK)
    }
    put("/{id}/own-account") {
        val body: SyncOwnAccountBody = call.receive()
        val account: AccountEntity = call.writableAccount(context, body.updatedAtEpochMs) ?: return@put
        if (!context.accounts.setOwnAccount(account.id, body.isOwn)) {
            return@put call.respondRejected("update_failed")
        }
        call.respondAccountVersion(context, account.id)
    }
    put("/{id}/utilization-target") {
        val body: SyncUtilizationTargetBody = call.receive()
        val account: AccountEntity = call.writableAccount(context, body.updatedAtEpochMs) ?: return@put
        if (!context.accounts.setUtilizationTarget(account.id, body.percent)) {
            return@put call.respondRejected("update_failed")
        }
        call.respondAccountVersion(context, account.id)
    }
}

private fun validateDetails(body: SyncAccountDetailsBody): Unit {
    require(body.displayName.isNotBlank()) { "displayName must not be blank" }
    require(body.bankCode.isNotBlank()) { "bankCode must not be blank" }
    require(body.lastDigits.trim().matches(Regex("^[0-9]{3,6}$"))) { "lastDigits must be 3-6 digits" }
    require(body.kind in setOf("CREDIT_CARD", "DEBIT_CARD", "BANK", "WALLET")) { "kind is invalid" }
    require(body.creditLimitMinor == null || body.creditLimitMinor >= 0L) { "creditLimitMinor must be >= 0" }
    require(AccountApproval.canApprove(body.kind, body.creditLimitMinor)) {
        "a credit card needs a credit limit above 0"
    }
    require(body.rewardBaseBps == null || body.rewardBaseBps >= 0) { "rewardBaseBps must be >= 0" }
    require(body.statementDay == null || body.statementDay in AccountStatementDay.VALID) {
        "statementDay must be 1-31 or null"
    }
    require(body.utilizationTargetPercent == null || UtilizationTarget.isValid(body.utilizationTargetPercent)) {
        "utilizationTargetPercent must be 0-100"
    }
}

private suspend fun SyncContext.liveAccount(id: String): AccountEntity? =
    accounts.listActiveAccounts().firstOrNull { it.id == id }

private suspend fun ApplicationCall.writableAccount(context: SyncContext, updatedAtEpochMs: Long): AccountEntity? {
    val id: String = pathUuid()
    val account: AccountEntity? = context.liveAccount(id)
    if (!isNewerWrite(id, account?.updatedAtEpochMs, updatedAtEpochMs, context.clock)) {
        return null
    }
    return account
}

private suspend fun ApplicationCall.respondAccountVersion(context: SyncContext, id: String): Unit {
    val updatedAt: Long = context.liveAccount(id)?.updatedAtEpochMs ?: context.clock.millis()
    respond(HttpStatusCode.OK, SyncMutationResponse(id, updatedAt))
}

private suspend fun ApplicationCall.respondIdentifiers(
    context: SyncContext,
    accountId: String,
    status: HttpStatusCode
): Unit {
    // The phone hides parser-learned rows.
    val items: List<SyncAccountIdentifierResponse> = context.accounts.listIdentifiers(accountId)
        .filter { row -> row.source != AccountIdentifierEntity.SOURCE_PARSER }
        .map { row ->
            SyncAccountIdentifierResponse(
                id = row.id,
                bankCode = row.value.substringBefore(':'),
                digits = row.value.substringAfter(':', ""),
                source = row.source,
                createdAtEpochMs = row.createdAtEpochMs,
                updatedAtEpochMs = row.updatedAtEpochMs
            )
        }
    respond(status, SyncAccountIdentifiersResponse(items))
}
