package com.ftracker.mobile.core.network

import com.ftracker.mobile.core.transactions.CounterpartyIdentifiers
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyRename
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyRepository
import com.ftracker.mobile.feature.transactions.data.MergeUndo
import com.ftracker.mobile.feature.transactions.data.SplitUndo
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable

@Serializable
data class SyncPayeeResponse(
    val id: String,
    val displayName: String,
    val kind: String,
    val updatedAtEpochMs: Long,
    val categoryId: String?,
    val isAutoApproveAllowed: Boolean,
    /** False for the user's own accounts: the edit routes refuse them. */
    val canEdit: Boolean,
    val similarCount: Int
)

@Serializable
data class SyncUnlinkedVpaResponse(
    val vpa: String,
    val alertCount: Int,
    val lastSeenAtEpochMs: Long,
    val merchantName: String?
)

@Serializable
data class SyncUnlinkedVpasResponse(val items: List<SyncUnlinkedVpaResponse>)

@Serializable
data class SyncVpaPreviewResponse(val pastCount: Int, val seenAs: String?)

@Serializable
data class SyncPayeeCreateBody(val displayName: String, val kind: String)

@Serializable
data class SyncPayeeCreatedResponse(val id: String)

@Serializable
data class SyncPayeeNameBody(val name: String, val updatedAtEpochMs: Long)

@Serializable
data class SyncPayeeRenameResponse(val id: String, val updatedAtEpochMs: Long, val previousName: String)

@Serializable
data class SyncPayeeMergeBody(val intoId: String, val updatedAtEpochMs: Long)

@Serializable
data class SyncMergeUndo(
    val fromId: String,
    val intoId: String,
    val identifierIds: List<String>,
    val transactionIds: List<String>,
    val didOptOutTarget: Boolean
)

@Serializable
data class SyncPayeeSplitBody(val identifierIds: List<String>, val newName: String, val updatedAtEpochMs: Long)

@Serializable
data class SyncSplitUndo(val originalId: String, val splitId: String, val identifierIds: List<String>)

@Serializable
data class SyncPayeeVpaBody(val vpa: String, val applyToPast: Boolean, val updatedAtEpochMs: Long)

@Serializable
data class SyncOwnVpaBody(val accountId: String, val vpa: String, val applyToPast: Boolean)

@Serializable
data class SyncLinkedResponse(val linked: Int)

/** Null [identifierIds] forgets the whole payee. */
@Serializable
data class SyncForgetIdentifiersBody(val identifierIds: List<String>? = null, val updatedAtEpochMs: Long)

@Serializable
data class SyncIdentifierIds(val identifierIds: List<String>)

@Serializable
data class SyncPayeeAutoFileBody(val isAllowed: Boolean, val updatedAtEpochMs: Long)

@Serializable
data class SyncPayeeCategoryBody(val categoryId: String, val updatedAtEpochMs: Long)

@Serializable
data class SyncAppliedResponse(val applied: Int)

internal fun Route.syncPayeeRoutes(context: SyncContext): Unit {
    val payees: CounterpartyRepository = context.parity.counterparties ?: return
    route("/payees") {
        install(createSyncPinPlugin(context.pin))
        get("/unlinked-vpas") {
            val rows: List<SyncUnlinkedVpaResponse> = context.parity.unlinkedVpas().map { row ->
                SyncUnlinkedVpaResponse(row.vpa, row.alertCount, row.lastSeenAt, row.merchantName)
            }
            call.respond(HttpStatusCode.OK, SyncUnlinkedVpasResponse(rows))
        }
        get("/vpa-preview") {
            val vpa: String = validVpa(call.request.queryParameters["vpa"].orEmpty())
            call.respond(HttpStatusCode.OK, SyncVpaPreviewResponse(payees.countPastByVpa(vpa), payees.seenAsName(vpa)))
        }
        get("/{id}") {
            val row: CounterpartyEntity = payees.find(call.pathUuid())?.takeIf { it.deletedAtEpochMs == null }
                ?: return@get call.respondNotFound()
            call.respond(
                HttpStatusCode.OK,
                SyncPayeeResponse(
                    id = row.id,
                    displayName = row.displayName,
                    kind = row.kind,
                    updatedAtEpochMs = row.updatedAtEpochMs,
                    categoryId = context.payeeCategoryId(row),
                    isAutoApproveAllowed = row.isAutoApproveAllowed,
                    canEdit = row.kind != OWN_ACCOUNT,
                    similarCount = context.repository.countSimilarToCounterparty(row.id)
                )
            )
        }
        post {
            val body: SyncPayeeCreateBody = call.receive()
            val name: String = requireNotNull(CounterpartyRename.trimmedName(body.displayName)) {
                "displayName must be 1..60 characters"
            }
            require(body.kind == "PERSON" || body.kind == "MERCHANT") { "kind must be PERSON or MERCHANT" }
            val id: String = payees.create(name, body.kind) ?: return@post call.respondRejected("create_failed")
            call.respond(HttpStatusCode.Created, SyncPayeeCreatedResponse(id))
        }
        put("/{id}/name") {
            val body: SyncPayeeNameBody = call.receive()
            val row: CounterpartyEntity = call.writablePayee(context, payees, body.updatedAtEpochMs) ?: return@put
            require(CounterpartyRename.trimmedName(body.name) != null) { "name must be 1..60 characters" }
            if (!payees.rename(row.id, body.name)) {
                return@put call.respondRejected("rename_failed")
            }
            call.respondRenamed(payees, row)
        }
        post("/{id}/name/undo") {
            val body: SyncPayeeNameBody = call.receive()
            val row: CounterpartyEntity = call.writablePayee(context, payees, body.updatedAtEpochMs) ?: return@post
            if (!payees.undoRename(row.id, body.name)) {
                return@post call.respondRejected("rename_failed")
            }
            call.respondRenamed(payees, row)
        }
        post("/{id}/merge") {
            val body: SyncPayeeMergeBody = call.receive()
            requireValidUuid(body.intoId)
            val row: CounterpartyEntity = call.writablePayee(context, payees, body.updatedAtEpochMs) ?: return@post
            val target: CounterpartyEntity? = payees.find(body.intoId)
            val undo: MergeUndo = target?.takeIf { it.kind != OWN_ACCOUNT }
                ?.let { payees.merge(row.id, it.id) }
                ?: return@post call.respondRejected("merge_failed")
            call.respond(
                HttpStatusCode.OK,
                SyncMergeUndo(
                    undo.fromId, undo.intoId, undo.identifierIds, undo.transactionIds, undo.didOptOutTarget
                )
            )
        }
        post("/merge/undo") {
            val body: SyncMergeUndo = call.receive()
            (listOf(body.fromId, body.intoId) + body.identifierIds + body.transactionIds)
                .forEach { requireValidUuid(it) }
            if (payees.findAnyState(body.fromId)?.deletedAtEpochMs == null) {
                return@post call.respondRejected("not_merged")
            }
            payees.undoMerge(
                MergeUndo(body.fromId, body.intoId, body.identifierIds, body.transactionIds, body.didOptOutTarget)
            )
            call.respond(HttpStatusCode.NoContent)
        }
        post("/{id}/split") {
            val body: SyncPayeeSplitBody = call.receive()
            val row: CounterpartyEntity = call.writablePayee(context, payees, body.updatedAtEpochMs) ?: return@post
            val name: String = requireNotNull(CounterpartyRename.trimmedName(body.newName)) {
                "newName must be 1..60 characters"
            }
            val splitId: String = payees.split(row.id, body.identifierIds, name)
                ?: return@post call.respondRejected("split_failed")
            call.respond(HttpStatusCode.OK, SyncSplitUndo(row.id, splitId, body.identifierIds))
        }
        post("/split/undo") {
            val body: SyncSplitUndo = call.receive()
            (listOf(body.originalId, body.splitId) + body.identifierIds).forEach { requireValidUuid(it) }
            if (!payees.undoSplit(SplitUndo(body.originalId, body.splitId, body.identifierIds))) {
                return@post call.respondRejected("undo_failed")
            }
            call.respond(HttpStatusCode.NoContent)
        }
        post("/{id}/vpa") {
            val body: SyncPayeeVpaBody = call.receive()
            val row: CounterpartyEntity = call.writablePayee(context, payees, body.updatedAtEpochMs) ?: return@post
            val linked: Int = context.repository.linkVpa(row.id, validVpa(body.vpa), body.applyToPast)
            call.respond(HttpStatusCode.OK, SyncLinkedResponse(linked))
        }
        post("/link-own-vpa") {
            val body: SyncOwnVpaBody = call.receive()
            requireValidUuid(body.accountId)
            val vpa: String = validVpa(body.vpa)
            val account: AccountEntity? =
                context.accounts.listActiveAccounts().firstOrNull { it.id == body.accountId }
            if (account == null || !account.isOwnAccount || !account.isApproved || account.isArchived ||
                account.kind !in setOf("BANK", "DEBIT_CARD")
            ) {
                return@post call.respondRejected("not_own_bank_account")
            }
            val linked: Int = context.repository.linkOwnVpa(account.id, vpa, body.applyToPast)
            call.respond(HttpStatusCode.OK, SyncLinkedResponse(linked))
        }
        post("/{id}/identifiers/forget") {
            val body: SyncForgetIdentifiersBody = call.receive()
            val row: CounterpartyEntity = call.writablePayee(context, payees, body.updatedAtEpochMs) ?: return@post
            val owned: List<String> = payees.listIdentifiers(row.id).map { it.id }
            val ids: List<String> = body.identifierIds ?: owned
            if (ids.isEmpty() || !owned.containsAll(ids)) {
                return@post call.respondRejected("unknown_identifier")
            }
            ids.forEach { payees.forgetIdentifier(it) }
            call.respond(HttpStatusCode.OK, SyncIdentifierIds(ids))
        }
        post("/{id}/identifiers/restore") {
            val id: String = call.pathUuid()
            val body: SyncIdentifierIds = call.receive()
            body.identifierIds.forEach { requireValidUuid(it) }
            body.identifierIds.forEach { payees.restoreIdentifier(it) }
            call.respond(HttpStatusCode.OK, SyncIdentifierIds(payees.listIdentifiers(id).map { it.id }))
        }
        put("/{id}/auto-file") {
            val body: SyncPayeeAutoFileBody = call.receive()
            val row: CounterpartyEntity = call.writablePayee(context, payees, body.updatedAtEpochMs) ?: return@put
            payees.setAutoApproveAllowed(row.id, body.isAllowed)
            val updatedAt: Long = payees.find(row.id)?.updatedAtEpochMs ?: body.updatedAtEpochMs
            call.respond(HttpStatusCode.OK, SyncMutationResponse(row.id, updatedAt))
        }
        put("/{id}/default-category") {
            val body: SyncPayeeCategoryBody = call.receive()
            val row: CounterpartyEntity = call.writablePayee(context, payees, body.updatedAtEpochMs) ?: return@put
            val categoryId: String = requireNotNull(validCategoryId(body.categoryId)) { "categoryId is required" }
            context.rules.addForCounterparty(row.id, row.displayName, categoryId)
            // The phone keeps an existing payee rule, so report what now applies rather than what was asked.
            call.respond(HttpStatusCode.OK, SyncPayeeCategoryBody(context.payeeCategoryId(row) ?: categoryId, row.updatedAtEpochMs))
        }
        post("/{id}/apply-to-similar") {
            val id: String = call.pathUuid()
            call.respond(
                HttpStatusCode.OK,
                SyncAppliedResponse(context.repository.applyCounterpartyToSimilar(id))
            )
        }
    }
}

private suspend fun SyncContext.payeeCategoryId(row: CounterpartyEntity): String? =
    rules.listRules().firstOrNull { rule -> rule.counterpartyId == row.id }?.categoryId ?: row.defaultCategoryId

private suspend fun ApplicationCall.writablePayee(
    context: SyncContext,
    payees: CounterpartyRepository,
    updatedAtEpochMs: Long
): CounterpartyEntity? {
    val id: String = pathUuid()
    val row: CounterpartyEntity? = payees.find(id)?.takeIf { it.deletedAtEpochMs == null }
    if (!isNewerWrite(id, row?.updatedAtEpochMs, updatedAtEpochMs, context.clock) || row == null) {
        return null
    }
    if (row.kind == OWN_ACCOUNT) {
        respondRejected("own_account")
        return null
    }
    return row
}

private suspend fun ApplicationCall.respondRenamed(
    payees: CounterpartyRepository,
    before: CounterpartyEntity
): Unit {
    val updatedAt: Long = payees.find(before.id)?.updatedAtEpochMs ?: before.updatedAtEpochMs
    respond(HttpStatusCode.OK, SyncPayeeRenameResponse(before.id, updatedAt, before.displayName))
}

private fun validVpa(raw: String): String {
    val vpa: String = CounterpartyIdentifiers.canonicalVpa(raw.trim())
    require(vpa.contains("@") && vpa.length <= 100) { "vpa must be a UPI ID" }
    return vpa
}

private const val OWN_ACCOUNT: String = "OWN_ACCOUNT"
