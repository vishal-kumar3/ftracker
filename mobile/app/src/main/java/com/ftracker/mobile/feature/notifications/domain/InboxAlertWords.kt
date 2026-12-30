package com.ftracker.mobile.feature.notifications.domain

import com.ftracker.mobile.core.transactions.TeachSpan
import com.ftracker.mobile.core.transactions.TeachToken
import com.ftracker.mobile.core.transactions.TemplateSlot
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.transactions.UserTemplateMatcher

enum class HighlightKind { AMOUNT, CARD, NAME }

data class Highlight(val range: IntRange, val kind: HighlightKind)

/** Which words of a bank message were used, and which ones can teach a new format. */
object InboxAlertWords {
    private const val CURRENCY: String = """(?:₹|\brs\.?|\binr)"""
    private val currencyAmount: Regex = Regex("""(?i)$CURRENCY\s*[0-9][0-9,]*(?:\.[0-9]{1,2})?""")
    private val plainAmount: Regex = Regex("""\b[0-9][0-9,]*(?:\.[0-9]{1,2})?\b""")
    private val currencyWord: Regex = Regex("""(?i)^(?:₹|rs\.?|inr)$""")
    private val currencyStart: Regex = Regex("""(?i)^(?:₹|rs\.?|inr)\s*[0-9]""")
    private val decimalWord: Regex = Regex("""^[0-9][0-9,]*\.[0-9]{2}[.,;:]?$""")

    fun highlights(text: String, amountMinor: Long?, lastDigits: String?, merchant: String?): List<Highlight> {
        val found: MutableList<Highlight> = mutableListOf()
        if (amountMinor != null) {
            val matches: (MatchResult) -> Boolean = { match ->
                UserTemplateMatcher.parseAmount(match.value) == amountMinor
            }
            (currencyAmount.findAll(text).firstOrNull(matches) ?: plainAmount.findAll(text).firstOrNull(matches))
                ?.let { match -> found += Highlight(match.range, HighlightKind.AMOUNT) }
        }
        fun addFirstFree(word: String?, kind: HighlightKind): Unit {
            if (word.isNullOrBlank()) {
                return
            }
            var start: Int = text.indexOf(word, ignoreCase = true)
            while (start >= 0) {
                val range: IntRange = start until start + word.length
                if (found.none { item -> item.range.first <= range.last && range.first <= item.range.last }) {
                    found += Highlight(range, kind)
                    return
                }
                start = text.indexOf(word, start + 1, ignoreCase = true)
            }
        }
        addFirstFree(lastDigits, HighlightKind.CARD)
        addFirstFree(merchant, HighlightKind.NAME)
        return found.sortedBy { item -> item.range.first }
    }

    fun amountMinor(token: TeachToken): Long? =
        UserTemplateMatcher.parseAmount(token.text)?.takeIf { value -> value > 0L }

    /** The word after "Rs", else one with paise. Bare integers are too often refs or dates to guess. */
    fun guessAmountIndex(tokens: List<TeachToken>): Int? {
        val withCurrency: Int = tokens.indices.firstOrNull { index ->
            amountMinor(tokens[index]) != null &&
                (currencyStart.containsMatchIn(tokens[index].text) ||
                    (index > 0 && currencyWord.matches(tokens[index - 1].text)))
        } ?: -1
        if (withCurrency >= 0) {
            return withCurrency
        }
        return tokens.indices.firstOrNull { index ->
            decimalWord.matches(tokens[index].text) && amountMinor(tokens[index]) != null
        }
    }

    fun directionIndex(tokens: List<TeachToken>, type: TransactionType): Int? =
        tokens.indices.firstOrNull { index -> UserTemplateMatcher.directionOf(tokens[index].text) == type }

    fun guessDirection(tokens: List<TeachToken>): TransactionType? =
        tokens.firstNotNullOfOrNull { token -> UserTemplateMatcher.directionOf(token.text) }

    /** Null when the pick cannot be taught: no amount, or no word in the message says which way it went. */
    fun teachSpans(tokens: List<TeachToken>, amountIndex: Int?, type: TransactionType?): List<TeachSpan>? {
        val amount: TeachToken = tokens.getOrNull(amountIndex ?: return null) ?: return null
        if (amountMinor(amount) == null) {
            return null
        }
        val direction: TeachToken = tokens[directionIndex(tokens, type ?: return null) ?: return null]
        return listOf(
            TeachSpan(amount.start, amount.end, TemplateSlot.AMOUNT),
            TeachSpan(direction.start, direction.end, TemplateSlot.DIRECTION)
        )
    }
}
