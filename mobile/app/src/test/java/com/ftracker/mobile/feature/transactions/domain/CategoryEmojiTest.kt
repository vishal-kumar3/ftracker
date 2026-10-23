package com.ftracker.mobile.feature.transactions.domain

import com.ftracker.mobile.feature.notifications.domain.EmojiSuggester
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class CategoryEmojiTest {
    @Test
    fun normalize_acceptsOneGrapheme_blankIsNull(): Unit {
        assertEquals("🏋️", CategoryEmoji.normalize(" 🏋️ ", isBuiltIn = false))
        assertEquals("☕", CategoryEmoji.normalize("☕", isBuiltIn = false))
        assertNull(CategoryEmoji.normalize("", isBuiltIn = false))
        assertNull(CategoryEmoji.normalize(null, isBuiltIn = true))
    }

    @Test
    fun normalize_rejectsTwoGraphemes_tooLong_andBuiltIns(): Unit {
        assertFailsWith<IllegalArgumentException> { CategoryEmoji.normalize("☕🍺", isBuiltIn = false) }
        assertFailsWith<IllegalArgumentException> { CategoryEmoji.normalize("gym", isBuiltIn = false) }
        assertFailsWith<IllegalArgumentException> { CategoryEmoji.normalize("a".repeat(17), isBuiltIn = false) }
        assertFailsWith<IllegalArgumentException> { CategoryEmoji.normalize("🍔", isBuiltIn = true) }
    }

    @Test
    fun store_createUpdate_keepsBuiltInsEmojiFree(): Unit = runTest {
        val store: InMemoryCategoryStore = InMemoryCategoryStore()
        store.replaceAll(listOf(LedgerCategory("dining", "Dining", 0, isBuiltIn = true, updatedAtEpochMs = 0L)))
        val created: LedgerCategory = store.create("Gym", "🏋️", nowEpochMs = 1L)
        assertEquals("🏋️ Gym", created.displayLabel)
        store.update(created.id, "Fitness", "⛽", nowEpochMs = 2L)
        store.update("dining", "Food", "🍔", nowEpochMs = 2L)
        val actual: Map<String, LedgerCategory> = store.listCategories().associateBy { row -> row.id }
        assertEquals("⛽", actual.getValue(created.id).emoji)
        assertEquals("Food", actual.getValue("dining").label)
        assertNull(actual.getValue("dining").emoji)
    }

    @Test
    fun suggest_keywordWords_elseTag(): Unit {
        assertEquals("🏋️", EmojiSuggester.suggest("Gym"))
        assertEquals("☕", EmojiSuggester.suggest("Morning coffee"))
        assertEquals("🐶", EmojiSuggester.suggest("Pets"))
        assertEquals("👶", EmojiSuggester.suggest("Kids"))
        assertEquals("⛽", EmojiSuggester.suggest("Petrol"))
        assertEquals("✈️", EmojiSuggester.suggest("Travel"))
        assertEquals("🏠", EmojiSuggester.suggest("Rent"))
        assertEquals("💇", EmojiSuggester.suggest("Salon"))
        assertEquals("🎓", EmojiSuggester.suggest("Education"))
        assertEquals(EmojiSuggester.FALLBACK, EmojiSuggester.suggest("Card fees"))
        assertEquals(EmojiSuggester.FALLBACK, EmojiSuggester.suggest(""))
    }
}
