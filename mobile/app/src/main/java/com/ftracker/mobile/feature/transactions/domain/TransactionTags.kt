package com.ftracker.mobile.feature.transactions.domain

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

    const val MAX_TAGS: Int = 8
    const val MAX_TAG_LENGTH: Int = 32
    const val MAX_NOTE_LENGTH: Int = 500
}
