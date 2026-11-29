package com.ftracker.mobile.feature.insights.domain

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
        val scenarios: JsonArray = root.getValue("scenarios").jsonArray
        assertEquals(16, scenarios.size)
        for (element: JsonElement in scenarios) {
            val scenario: JsonObject = element.jsonObject
            val name: String = scenario.getValue("name").jsonPrimitive.content
            val now: Long = scenario.getValue("nowEpochMs").jsonPrimitive.long
            val choice: SpendChoice = toChoice(scenario.getValue("choice").jsonObject)
            val resolved: ResolvedSpendChoice = choice.resolve(now)
            val r: SpendComparisonResult = SpendComparison.compare(
                rows, emptyList(), SpendScope.Combined, resolved.period, resolved.basis, now, choice.sameDayToDate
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
        fun str(x: JsonObject, k: String): String? = x[k]?.jsonPrimitive?.contentOrNull
        return SpendChoice.fromStored(
            str(p, "kind"), str(p, "start"), str(p, "end"),
            str(c, "kind"), str(c, "start"), str(c, "end"),
            o.getValue("sameDayToDate").jsonPrimitive.booleanOrNull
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
