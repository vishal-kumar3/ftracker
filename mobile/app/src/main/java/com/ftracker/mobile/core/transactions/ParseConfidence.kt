package com.ftracker.mobile.core.transactions

enum class ParseConfidenceBand {
    HIGH,
    MEDIUM,
    LOW
}

enum class ParseConfidenceReason {
    TRUSTED_SENDER,
    SENDER_BANK_MISMATCH,
    DIGITS_PRESENT,
    DIGITS_3,
    PAYEE_FROM_PATTERN,
    PAYEE_CLEANED,
    REFERENCE,
    GENERIC_PATTERN,
    CHAT_SOURCE,
    TRUNCATED
}
