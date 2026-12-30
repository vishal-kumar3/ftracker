package com.ftracker.mobile.feature.transactions.domain

import com.ftracker.mobile.core.transactions.MoneyInSignals
import com.ftracker.mobile.feature.insights.domain.MoneyKindTags
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object TransactionTags {
    private val json: Json = Json { ignoreUnknownKeys = true }

    fun normalize(rawTags: List<String>): List<String> {
        val seen: MutableSet<String> = linkedSetOf()
        for (raw: String in rawTags) {
            val tag: String = raw.trim().lowercase()
            if (tag.isEmpty() || tag.length > MAX_TAG_LENGTH) {
                continue
            }
            seen.add(tag)
            if (seen.size >= MAX_TAGS) {
                break
            }
        }
        return seen.toList()
    }

    fun encode(tags: List<String>): String? {
        val normalized: List<String> = normalize(tags)
        if (normalized.isEmpty()) {
            return null
        }
        return json.encodeToString(normalized)
    }

    fun decode(tagsJson: String?): List<String> {
        if (tagsJson.isNullOrBlank()) {
            return emptyList()
        }
        return runCatching { normalize(json.decodeFromString<List<String>>(tagsJson)) }
            .getOrDefault(emptyList())
    }

    /** Tags the app sets itself. Screens never show or let the user type over them, but must save them back. */
    fun isInternal(tag: String): Boolean = tag in INTERNAL_TAGS

    private val INTERNAL_TAGS: Set<String> = setOf(
        MoneyInSignals.TAG_REFUND,
        MoneyInSignals.TAG_CASHBACK,
        MoneyInSignals.TAG_REPAYMENT,
        MoneyInSignals.TAG_BILL_PAYMENT,
        MoneyKindTags.OWN_TRANSFER,
        MoneyKindTags.INVESTMENT,
        MoneyKindTags.SPLIT_PAYBACK,
        MoneyKindTags.ONE_OFF,
        MoneyKindTags.NOT_ONE_OFF,
        MoneyKindTags.NOT_RECURRING,
        FamiliarSpendAutoApprove.AUTO_FILED_TAG,
        StatementLineMatcher.STATEMENT_ONLY_TAG
    )

    const val MAX_TAGS: Int = 8
    const val MAX_TAG_LENGTH: Int = 32
    const val MAX_NOTE_LENGTH: Int = 500
}
