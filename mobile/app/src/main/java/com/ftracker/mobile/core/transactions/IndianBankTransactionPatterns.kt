package com.ftracker.mobile.core.transactions

object IndianBankTransactionPatterns {
    private val options: Set<RegexOption> = setOf(RegexOption.IGNORE_CASE)
    private const val amount: String = "(?<amount>[0-9,]+(?:\\.[0-9]{1,2})?)"
    private const val balance: String = "(?<balance>[0-9,]+(?:\\.[0-9]{1,2})?)"
    private const val instrument: String = "(?<instrument>[xX*•·\\-\\s]*[0-9]{3,6})"
    private const val reference: String = "(?<reference>[a-zA-Z0-9]{6,})"
    private const val merchant: String = "(?<merchant>[a-zA-Z0-9 ._&/@\\-]+?)"
    val all: List<BankTransactionPattern> = listOf(
        BankTransactionPattern(
            id = "hdfc-upi-debit",
            bankCode = "HDFC",
            bodyPattern = Regex(
                """(?:rs\.?|inr)\s*$amount\s+(?:has\s+been\s+)?(?:debited|spent|paid).*?(?:a/c|acct|account|card)\s*$instrument?.*?(?:upi[/-]$reference)?.*?(?:-|to|at|for)\s*$merchant(?:\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UPI,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            referenceGroup = "reference",
            confidenceBonus = 0.2
        ),
        BankTransactionPattern(
            id = "sbi-credit-card-spent",
            bankCode = "SBI",
            bodyPattern = Regex(
                """(?:rs\.?|inr)\s*$amount\s+spent\s+on\s+your\s+sbi\s+credit\s+card\s+ending\s+with\s*$instrument\s+at\s*$merchant\s+on\b.*?ref\s*no\.?\s*$reference""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UPI,
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            referenceGroup = "reference",
            confidenceBonus = 0.2
        ),
        BankTransactionPattern(
            id = "axis-upi-debit",
            bankCode = "AXIS",
            bodyPattern = Regex(
                """(?:rs\.?|inr)\s*$amount\s+(?:spent|debited|paid).*?(?:upi\s+to|to|at)\s*$merchant(?:\s+on|\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UPI,
            merchantGroup = "merchant",
            confidenceBonus = 0.18
        ),
        BankTransactionPattern(
            id = "sbi-upi-debit",
            bankCode = "SBI",
            bodyPattern = Regex(
                """(?:rs\.?|inr)\s*$amount\s+(?:transferred|debited|paid).*?(?:upi|ref).*?(?:to|at)\s*$merchant(?:\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UPI,
            merchantGroup = "merchant",
            confidenceBonus = 0.18
        ),
        BankTransactionPattern(
            id = "icici-debit",
            bankCode = "ICICI",
            bodyPattern = Regex(
                """(?:rs\.?|inr)\s*$amount\s+(?:debited|spent|paid).*?(?:from|on).*?(?:(?:a/c|acct|account|card)\s*$instrument)?.*?(?:at|to|for)\s*$merchant(?:\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UNKNOWN,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            confidenceBonus = 0.16
        ),
        BankTransactionPattern(
            id = "generic-debit",
            bankCode = null,
            bodyPattern = Regex(
                """(?:rs\.?|inr)\s*$amount\s+(?:has\s+been\s+)?(?:debited|deducted|spent|paid|withdrawn|transferred).*?(?:(?:a/c|acct|account|card)\s*$instrument)?.*?(?:avl|available|bal).*?(?:rs\.?|inr)\s*$balance""",
                options
            ),
            type = TransactionType.DEBIT,
            instrumentType = PaymentInstrumentType.UNKNOWN,
            instrumentGroup = "instrument",
            balanceGroup = "balance",
            confidenceBonus = 0.05
        ),
        BankTransactionPattern(
            id = "generic-credit",
            bankCode = null,
            bodyPattern = Regex(
                """(?:rs\.?|inr)\s*$amount\s+(?:has\s+been\s+)?(?:credited|received|deposited).*?(?:(?:a/c|acct|account|card)\s*$instrument)?.*?(?:avl|available|bal).*?(?:rs\.?|inr)\s*$balance""",
                options
            ),
            type = TransactionType.CREDIT,
            instrumentType = PaymentInstrumentType.UNKNOWN,
            instrumentGroup = "instrument",
            balanceGroup = "balance",
            confidenceBonus = 0.05
        )
    )
}
