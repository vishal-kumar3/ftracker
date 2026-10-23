package com.ftracker.mobile.feature.notifications.domain

object EmojiSuggester {
    const val FALLBACK: String = "🏷️"

    // Whole words (plus a plural s); a trailing * marks a stem. First hit in label order wins.
    // ponytail: English-only keyword table. Upgrade path is a per-locale table.
    private val KEYWORDS: Map<String, String> = linkedMapOf(
        "gym" to "🏋️",
        "fitness" to "🏋️",
        "workout" to "🏋️",
        "coffee" to "☕",
        "cafe" to "☕",
        "tea" to "☕",
        "beer" to "🍺",
        "bar" to "🍺",
        "drink" to "🍺",
        "alcohol" to "🍺",
        "food" to "🍔",
        "snack" to "🍔",
        "lunch" to "🍔",
        "pet" to "🐶",
        "dog" to "🐶",
        "vet" to "🐶",
        "kid" to "👶",
        "baby" to "👶",
        "child*" to "👶",
        "fuel" to "⛽",
        "petrol" to "⛽",
        "diesel" to "⛽",
        "travel*" to "✈️",
        "flight" to "✈️",
        "trip" to "✈️",
        "holiday" to "✈️",
        "rent" to "🏠",
        "home" to "🏠",
        "house*" to "🏠",
        "salon" to "💇",
        "hair*" to "💇",
        "barber" to "💇",
        "groom*" to "💇",
        "car" to "🚗",
        "cab" to "🚗",
        "taxi" to "🚗",
        "parking" to "🚗",
        "grocer*" to "🛒",
        "electric*" to "💡",
        "power" to "💡",
        "util*" to "💡",
        "phone" to "📱",
        "mobile" to "📱",
        "recharge" to "📱",
        "tax*" to "🧾",
        "work" to "💼",
        "office" to "💼",
        "business" to "💼",
        "movie" to "🎬",
        "cinema" to "🎬",
        "game*" to "🎮",
        "gaming" to "🎮",
        "music" to "🎵",
        "book" to "📚",
        "school" to "🎓",
        "college" to "🎓",
        "tuition" to "🎓",
        "course" to "🎓",
        "education" to "🎓",
        "medic*" to "💊",
        "pharma*" to "💊",
        "doctor" to "💊",
        "cloth*" to "👕",
        "fashion" to "👕",
        "gift" to "🎁"
    )

    fun suggest(label: String): String {
        val words: List<String> = label.lowercase().split(Regex("[^\\p{L}]+")).filter { word -> word.isNotEmpty() }
        for (word in words) {
            val hit: String? = KEYWORDS.entries.firstOrNull { (keyword: String, _) ->
                if (keyword.endsWith("*")) {
                    word.startsWith(keyword.dropLast(1))
                } else {
                    word == keyword || word == keyword + "s"
                }
            }?.value
            if (hit != null) {
                return hit
            }
        }
        return FALLBACK
    }
}
