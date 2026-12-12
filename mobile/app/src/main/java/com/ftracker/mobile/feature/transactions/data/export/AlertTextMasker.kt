package com.ftracker.mobile.feature.transactions.data.export

/**
 * Masks identifiers in raw alert text for CSV export: every digit in a run of 4+ digits that is
 * not a ₹/Rs/INR amount becomes `X` (account and card digits, references, phone numbers, years),
 * and the part of a UPI ID or email before `@` becomes `***`. Amounts and short numbers stay so
 * the text is still useful as a parser fixture. Names in free text are not detected.
 */
object AlertTextMasker {
    private val amount: Regex = Regex(
        """(?:₹|\b(?:rs\.?|inr))\s*[0-9][0-9,]*(?:\.[0-9]{1,2})?""",
        RegexOption.IGNORE_CASE
    )
    private val handle: Regex = Regex(
        """(?<![A-Za-z0-9.!#$%&'*+/=?^_`{|}~-])[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+(?=@[A-Za-z][A-Za-z0-9.\-]*)"""
    )
    private val longDigits: Regex = Regex("""\d{4,}""")

    fun mask(text: String): String {
        if (text.isEmpty()) {
            return text
        }
        val protectedRanges: List<IntRange> = amount.findAll(text).map { match -> match.range }.toList()
        val digitsMasked: String = longDigits.replace(text) { match ->
            if (protectedRanges.any { range -> match.range.first in range }) {
                match.value
            } else {
                "X".repeat(match.value.length)
            }
        }
        return handle.replace(digitsMasked, "***")
    }
}
