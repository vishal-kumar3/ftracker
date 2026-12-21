package com.ftracker.mobile.core.transactions

enum class AlertKind {
    TRANSACTION,
    STATEMENT,
    INFO,
    NOISE
}

data class TransactionParseResult(
    val normalizedText: String,
    val isFinancialCandidate: Boolean,
    val transaction: ParsedTransaction?,
    val statement: ParsedStatement? = null,
    val noiseReason: NoiseReason? = null,
    val alertKind: AlertKind = if (transaction != null) AlertKind.TRANSACTION
        else if (statement != null) AlertKind.STATEMENT
        else if (noiseReason != null) AlertKind.NOISE
        else AlertKind.INFO,
    val isTruncated: Boolean = false,
    val matchedPatternId: String? = null
) {
    val isCapturable: Boolean
        get() = isFinancialCandidate || noiseReason != null
}
