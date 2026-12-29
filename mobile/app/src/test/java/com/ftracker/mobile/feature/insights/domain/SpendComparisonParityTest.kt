package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetRow
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/** Same fixture the web spendComparison.test.ts reads: phone and web must agree on every field. */
class SpendComparisonParityTest {
    @Test
    fun phoneMatchesSharedWebComparisonFixture(): Unit {
        val root: JsonObject = Json.parseToJsonElement(
            File("../../web/src/lib/analytics/spendComparison.fixture.json").readText()
        ).jsonObject
        val rows: List<TransactionEntity> = root.getValue("rows").jsonArray.map { row -> toEntity(row.jsonObject) }
        val accounts: List<AccountEntity> = root.getValue("accounts").jsonArray.map { a -> toAccount(a.jsonObject) }
        val statements: List<CardStatementEntity> =
            root.getValue("statements").jsonArray.map { s -> toStatement(s.jsonObject) }
        val scenarios: JsonArray = root.getValue("scenarios").jsonArray
        assertEquals(28, scenarios.size)
        for (element: JsonElement in scenarios) {
            val scenario: JsonObject = element.jsonObject
            val name: String = scenario.getValue("name").jsonPrimitive.content
            val now: Long = scenario.getValue("nowEpochMs").jsonPrimitive.long
            val eff: EffectiveSpendChoice = toChoice(scenario.getValue("choice").jsonObject).effective(accounts, statements)
            val resolved: ResolvedSpendChoice = eff.choice.resolve(now, eff.statementDay)
            val r: SpendComparisonResult = SpendComparison.compare(
                rows, accounts, eff.choice.scope, resolved.period, resolved.basis, now, eff.choice.sameDayToDate
            )
            val e: JsonObject = scenario.getValue("expected").jsonObject
            assertEquals(money(e, "current"), money(r.current), name)
            assertEquals(money(e, "comparison"), money(r.comparison), name)
            assertEquals(e.long("deltaMinor"), r.deltaMinor, name)
            assertEquals(e.int("currentDays"), r.currentDays, name)
            assertEquals(e.int("comparisonDays"), r.comparisonDays, name)
            assertEquals(e.long("currentPerDayMinor"), r.currentPerDayMinor, name)
            assertEquals(e.long("comparisonPerDayMinor"), r.comparisonPerDayMinor, name)
            assertEquals(e.getValue("isClamped").jsonPrimitive.boolean, r.isClamped, name)
            assertEquals(e.getValue("showPerDay").jsonPrimitive.boolean, r.showPerDay, name)
            assertEquals(causes(e, "topCategory"), r.topCategoryCauses.map { it.key to it.deltaMinor }, name)
            assertEquals(causes(e, "topMerchant"), r.topMerchantCauses.map { it.key to it.deltaMinor }, name)
        }
    }

    @Test
    fun phoneBridgeMatchesSharedWebBridgeFixture(): Unit {
        val root: JsonObject = Json.parseToJsonElement(
            File("../../web/src/lib/analytics/spendComparison.fixture.json").readText()
        ).jsonObject
        val bridge: JsonObject = root.getValue("bridge").jsonObject
        val rows: List<TransactionEntity> = bridge.getValue("rows").jsonArray.map { row -> toEntity(row.jsonObject) }
        val scenarios: JsonArray = bridge.getValue("scenarios").jsonArray
        assertEquals(4, scenarios.size)
        for (element: JsonElement in scenarios) {
            val sc: JsonObject = element.jsonObject
            val name: String = sc.getValue("name").jsonPrimitive.content
            val scopeObj: JsonObject = sc.getValue("scope").jsonObject
            val scope: SpendScope = if (scopeObj.getValue("kind").jsonPrimitive.content == "account") {
                SpendScope.Account(scopeObj.getValue("accountId").jsonPrimitive.content)
            } else {
                SpendScope.Combined
            }
            val hide: Boolean = sc.getValue("hideInvestments").jsonPrimitive.boolean
            val b: SpendBridge = SpendBridge.compute(rows, emptyList(), scope, sc.long("startMs"), sc.long("endMs"), hide)
            val e: JsonObject = sc.getValue("expected").jsonObject
            assertEquals(
                listOf("moneyOut", "ownTransfer", "billPayment", "investment", "gross", "refund", "cashback",
                    "splitPayback", "net", "oneOff", "everyday").map { k -> e.long(k) },
                listOf(b.moneyOutMinor, b.ownTransferMinor, b.billPaymentMinor, b.investmentMinor, b.grossMinor,
                    b.refundMinor, b.cashbackMinor, b.splitPaybackMinor, b.netMinor, b.oneOffMinor, b.everydayMinor),
                name
            )
            assertEquals(hide, b.investmentsHidden, name)
            // The comparison engine feeds on the same filter.
            val cmp: SpendBreakdown = SpendBreakdown.compute(rows, emptyList(), scope, sc.long("startMs"), sc.long("endMs"), hide)
            assertEquals(listOf(e.long("gross"), e.long("net"), e.long("splitPayback")),
                listOf(cmp.grossMinor, cmp.netMinor, cmp.splitPaybackMinor), name)
            assertEquals(b.rows.getValue(BridgeLine.GROSS).size,
                b.rows.getValue(BridgeLine.EVERYDAY).size + b.rows.getValue(BridgeLine.ONE_OFF).size, name)
        }
    }

    @Test
    fun phoneBridgeAutoFlagEdgesMatchSharedFixture(): Unit {
        val root: JsonObject = Json.parseToJsonElement(
            File("../../web/src/lib/analytics/spendComparison.fixture.json").readText()
        ).jsonObject
        val bridge: JsonObject = root.getValue("bridge").jsonObject
        val auto: JsonObject = bridge.getValue("autoFlag").jsonObject
        val rows: List<TransactionEntity> = (auto.getValue("rows").jsonArray)
            .map { row -> toEntity(row.jsonObject) }
        val scenarios: JsonArray = auto.getValue("scenarios").jsonArray
        assertEquals(2, scenarios.size)
        assertEquals(120_000L, SpendBridge.medianDebitMinor(rows, emptyList(), SpendScope.Combined, false))
        for (element: JsonElement in scenarios) {
            val sc: JsonObject = element.jsonObject
            val name: String = sc.getValue("name").jsonPrimitive.content
            val hide: Boolean = sc.getValue("hideInvestments").jsonPrimitive.boolean
            val b: SpendBridge = SpendBridge.compute(rows, emptyList(), SpendScope.Combined, sc.long("startMs"), sc.long("endMs"), hide)
            val e: JsonObject = sc.getValue("expected").jsonObject
            assertEquals(
                listOf("moneyOut", "ownTransfer", "billPayment", "investment", "gross", "refund", "cashback",
                    "splitPayback", "net", "oneOff", "everyday").map { k -> e.long(k) },
                listOf(b.moneyOutMinor, b.ownTransferMinor, b.billPaymentMinor, b.investmentMinor, b.grossMinor,
                    b.refundMinor, b.cashbackMinor, b.splitPaybackMinor, b.netMinor, b.oneOffMinor, b.everydayMinor),
                name
            )
            assertEquals(
                e.getValue("oneOffIds").jsonArray.map { id -> id.jsonPrimitive.content }.sorted(),
                b.rows.getValue(BridgeLine.ONE_OFF).map { row -> row.id }.sorted(),
                name
            )
        }
    }

    @Test
    fun phoneInsightStripMatchesSharedWebFixture(): Unit {
        val root: JsonObject = Json.parseToJsonElement(
            File("../../web/src/lib/analytics/spendComparison.fixture.json").readText()
        ).jsonObject
        val insights: JsonObject = root.getValue("insights").jsonObject
        val baseRows: List<TransactionEntity> = insights.getValue("rows").jsonArray.map { row -> toEntity(row.jsonObject) }
        val scenarios: JsonArray = insights.getValue("scenarios").jsonArray
        assertEquals(16, scenarios.size)
        for (element: JsonElement in scenarios) {
            val sc: JsonObject = element.jsonObject
            val tagOverrides: JsonObject? = sc["tags"]?.jsonObject
            val extraRows: List<TransactionEntity> =
                sc["extraRows"]?.jsonArray?.map { row -> toEntity(row.jsonObject) } ?: emptyList()
            val rows: List<TransactionEntity> = (baseRows + extraRows).map { row ->
                tagOverrides?.get(row.id)?.jsonArray
                    ?.let { tags -> row.copy(tagsJson = TransactionTags.encode(tags.map { t -> t.jsonPrimitive.content })) }
                    ?: row
            }
            val name: String = sc.getValue("name").jsonPrimitive.content
            val custom: JsonArray? = sc["custom"]?.jsonArray
            val rolling: JsonArray? = sc["rolling"]?.jsonArray
            val period: SpendPeriod = if (rolling != null) {
                SpendPeriod.RollingWindow(rolling[0].jsonPrimitive.int, LocalDate.parse(rolling[1].jsonPrimitive.content))
            } else if (custom != null) {
                SpendPeriod.CustomRange(
                    LocalDate.parse(custom[0].jsonPrimitive.content), LocalDate.parse(custom[1].jsonPrimitive.content)
                )
            } else {
                SpendPeriod.CalendarMonth(sc.int("year"), sc.int("month"))
            }
            val now: Long = sc.long("nowMs")
            val selectedIds: List<String> =
                sc["scopeAccountIds"]?.jsonArray?.map { id -> id.jsonPrimitive.content } ?: emptyList()
            val scope: SpendScope = if (selectedIds.size >= 2) {
                SpendScope.ofIds(selectedIds)
            } else {
                sc["scopeAccountId"]?.jsonPrimitive?.content
                    ?.let { id: String -> SpendScope.Account(id) } ?: SpendScope.Combined
            }
            val accounts: List<AccountEntity> = sc["accounts"]?.jsonArray?.map { a -> toAccount(a.jsonObject) } ?: emptyList()
            val statements: List<CardStatementEntity> =
                sc["statements"]?.jsonArray?.map { x -> toStatement(x.jsonObject) } ?: emptyList()
            val budgets: List<CategoryBudgetRow> = sc["budgets"]?.jsonArray?.map { b ->
                CategoryBudgetRow(b.jsonObject.getValue("categoryId").jsonPrimitive.content, b.jsonObject.long("amountMinor"), 1L)
            } ?: emptyList()
            val result: SpendComparisonResult = SpendComparison.compare(
                rows, accounts, scope, period, ComparisonBasis.Single(period.previousEquivalent()), now
            )
            val bridge: SpendBridge = SpendBridge.compute(
                rows, accounts, scope, period.startEpochMs, period.endEpochMs
            )
            val actual: List<List<Any?>> = InsightStrip.pick(
                rows, accounts, scope, period, result, bridge, now, budgets = budgets, statements = statements
            ).map { i ->
                listOf(
                    i.kind.name, i.merchantKey, i.amountMinor, i.causeMinor, i.count, i.cadenceDays, i.dateEpochMs, i.rowIds,
                    i.subjectId, i.capMinor, i.isOverdue
                )
            }
            val expected: List<List<Any?>> = sc.getValue("expected").jsonArray.map { x ->
                val o: JsonObject = x.jsonObject
                listOf(
                    o.getValue("kind").jsonPrimitive.content, o.getValue("merchantKey").jsonPrimitive.contentOrNull,
                    o.long("amountMinor"), o.long("causeMinor"), o.int("count"), o.int("cadenceDays"), o.long("dateMs"),
                    o.getValue("rowIds").jsonArray.map { id -> id.jsonPrimitive.content },
                    o.getValue("subjectId").jsonPrimitive.contentOrNull, o.long("capMinor"),
                    o.getValue("isOverdue").jsonPrimitive.boolean
                )
            }
            assertEquals(expected, actual, name)
        }
    }

    private fun JsonObject.long(key: String): Long = getValue(key).jsonPrimitive.long

    private fun JsonObject.int(key: String): Int = getValue(key).jsonPrimitive.int

    private fun money(e: JsonObject, key: String): List<Long> {
        val m: JsonObject = e.getValue(key).jsonObject
        return listOf("gross", "refund", "cashback", "net").map { m.long(it) }
    }

    private fun money(b: SpendBreakdown): List<Long> =
        listOf(b.grossMinor, b.refundMinor, b.cashbackMinor, b.netMinor)

    private fun causes(e: JsonObject, key: String): List<Pair<String?, Long>> =
        e.getValue(key).jsonArray.map { c ->
            val o: JsonObject = c.jsonObject
            o.getValue("key").let { k -> if (k is JsonNull) null else k.jsonPrimitive.content } to o.long("deltaMinor")
        }

    private fun toChoice(o: JsonObject): SpendChoice {
        val p: JsonObject = o.getValue("period").jsonObject
        val c: JsonObject = o.getValue("comparison").jsonObject
        val s: JsonObject? = o["scope"]?.jsonObject
        fun str(x: JsonObject, k: String): String? = x[k]?.jsonPrimitive?.contentOrNull
        val selectedIds: String? = s?.takeIf { str(it, "kind") == "selected" }
            ?.get("accountIds")?.jsonArray?.joinToString(",") { id -> id.jsonPrimitive.content }
        return SpendChoice.fromStored(
            str(p, "kind"), str(p, "start"), str(p, "end"),
            str(c, "kind"), str(c, "start"), str(c, "end"),
            o.getValue("sameDayToDate").jsonPrimitive.booleanOrNull,
            s?.takeIf { str(it, "kind") == "account" }?.let { str(it, "accountId") },
            hideInvestments = null,
            scopeAccountIds = selectedIds
        )
    }

    private fun toAccount(a: JsonObject): AccountEntity = AccountEntity(
        id = a.getValue("id").jsonPrimitive.content, displayName = "AXIS ••••1234",
        kind = a.getValue("kind").jsonPrimitive.content, bankCode = "AXIS", lastDigits = "1234",
        currencyCode = "INR", creditLimitMinor = 10_000_000L, rewardBaseBps = null, rewardCategoryJson = null,
        colorHex = null, isArchived = a["isArchived"]?.jsonPrimitive?.boolean ?: false,
        isApproved = a["isApproved"]?.jsonPrimitive?.boolean ?: true, createdAtEpochMs = 1L, updatedAtEpochMs = 1L,
        deletedAtEpochMs = a["deletedAtEpochMs"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.long,
        statementDay = a["statementDay"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.int
    )

    private fun toStatement(s: JsonObject): CardStatementEntity {
        val date: Long = s.long("statementDateEpochMs")
        return CardStatementEntity(
            id = s.getValue("id").jsonPrimitive.content, accountId = s.getValue("accountId").jsonPrimitive.content,
            sourceAlertId = null, totalDueMinor = s["totalDueMinor"]?.jsonPrimitive?.long ?: 100_000L,
            minimumDueMinor = null, dueDateEpochMs = s["dueDateEpochMs"]?.jsonPrimitive?.long ?: date,
            statementDateEpochMs = date, paidMinor = s["paidMinor"]?.jsonPrimitive?.long ?: 0L,
            status = s["status"]?.jsonPrimitive?.content ?: "OPEN", createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L,
            deletedAtEpochMs = s["deletedAtEpochMs"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.long
        )
    }

    private fun toEntity(r: JsonObject): TransactionEntity {
        fun str(k: String): String? = r[k]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
        val at: Long = r.long("occurredAtEpochMs")
        val id: String = str("id")!!
        return TransactionEntity(
            id = id, sourceAlertId = "alert-$id", sourceBankCode = "HDFC", type = str("type")!!,
            amountMinor = r.long("amountMinor"), currencyCode = "INR", channel = "UPI",
            instrumentType = "CREDIT_CARD", instrumentLastDigits = "1234", merchantName = str("merchantName"),
            reference = null, availableBalanceMinor = null, confidence = 1.0, occurredAtEpochMs = at,
            createdAtEpochMs = at, updatedAtEpochMs = at,
            deletedAtEpochMs = r["deletedAtEpochMs"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.long,
            isReviewed = true,
            possibleDuplicateOfId = if (r.getValue("isPossibleDuplicate").jsonPrimitive.boolean) "twin-$id" else null,
            categoryId = str("categoryId"), accountId = str("accountId"),
            transferCounterpartyAccountId = null,
            tagsJson = TransactionTags.encode(r.getValue("tags").jsonArray.map { it.jsonPrimitive.content })
        )
    }
}
