package com.ftracker.mobile.core.transactions

object CounterpartyNameExtractor {
    private val labelledPayer: Regex = Regex(
        """(?i)\b(?:sent\s+by|received\s+from|from)\s*:?\s*(?<name>[a-z][a-z0-9 &.@'-]{1,60})"""
    )
    private val labelledPayee: Regex = Regex(
        """(?i)\b(?:paid\s+to|towards|at|to)\s*:?\s*(?<name>[a-z][a-z0-9 &.@'-]{1,60})"""
    )
    private val neftName: Regex = Regex(
        """(?i)\b(?:info\s+)?neft(?:-[^-\s]*)*-(?<name>[a-z][a-z0-9 &'-]{1,40})"""
    )

    fun extract(rawText: String, direction: TransactionType): String? {
        val match: MatchResult? = when (direction) {
            TransactionType.CREDIT -> labelledPayer.find(rawText) ?: neftName.find(rawText)
            TransactionType.DEBIT -> labelledPayee.find(rawText)
            TransactionType.TRANSFER -> labelledPayer.find(rawText) ?: labelledPayee.find(rawText)
        }
        return match?.groups?.get("name")?.value?.let(::clean)
    }

    fun clean(value: String): String? {
        val cleaned: String = value
            .replace(Regex("""(?i)\s+(?:upi|ref|utr|rrn|order|on|from|to|via|using|for)\b.*$"""), "")
            .replace(Regex("""(?i)https?://\S+"""), "")
            .replace(Regex("""[*•]{2,}"""), "")
            .trim()
        if (cleaned.length < 2) return null
        if (cleaned.contains(Regex("""(?i)\b(?:unable|view|terms|dispute|call|footer)\b"""))) return null
        return cleaned
    }
}
