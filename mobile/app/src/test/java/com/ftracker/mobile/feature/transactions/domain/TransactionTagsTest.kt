package com.ftracker.mobile.feature.transactions.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TransactionTagsTest {
    @Test
    fun normalizeTrimsLowercasesDedupesAndCaps(): Unit {
        val actual: List<String> = TransactionTags.normalize(
            listOf(" Work ", "WORK", "reimburse", "", "x".repeat(40)) +
                (1..12).map { index -> "t$index" }
        )
        assertEquals(
            listOf("work", "reimburse", "t1", "t2", "t3", "t4", "t5", "t6"),
            actual
        )
    }

    @Test
    fun decodingTheSameOrBrokenJsonTwiceGivesTheSameTags(): Unit {
        val tagsJson: String = """["Auto_Filed"]"""
        assertEquals(listOf("auto_filed"), TransactionTags.decode(tagsJson))
        assertEquals(listOf("auto_filed"), TransactionTags.decode(tagsJson))
        assertEquals(emptyList(), TransactionTags.decode("not json"))
        assertEquals(emptyList(), TransactionTags.decode("not json"))
    }

    @Test
    fun encodeDecodeRoundTrip(): Unit {
        val encoded: String? = TransactionTags.encode(listOf("Work", "client"))
        assertEquals("""["work","client"]""", encoded)
        assertEquals(listOf("work", "client"), TransactionTags.decode(encoded))
        assertNull(TransactionTags.encode(emptyList()))
        assertEquals(emptyList(), TransactionTags.decode(null))
    }
}
