package com.ftracker.mobile.core.transactions

data class TransactionParseResult(
    val normalizedText: String,
    val isFinancialCandidate: Boolean,
    val transaction: ParsedTransaction?,
    val statement: ParsedStatement? = null,
    val noiseReason: NoiseReason? = null,
    val matchedPatternId: String? = null
) {
    val isCapturable: Boolean
        get() = isFinancialCandidate || noiseReason != null
}
