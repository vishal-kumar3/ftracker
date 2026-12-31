package com.ftracker.mobile.core.transactions

object IndianBankTransactionPatterns {
    private val options: Set<RegexOption> = setOf(RegexOption.IGNORE_CASE)
    private const val inr: String = """(?:₹|rs\.?|inr)"""
    private const val amount: String = "(?<amount>[0-9,]+(?:\\.[0-9]{1,2})?)"
    private const val balance: String = "(?<balance>[0-9,]+(?:\\.[0-9]{1,2})?)"
    private const val instrument: String = "(?<instrument>[xX*•·\\-\\s]*[0-9]{3,6})"
    private const val reference: String = "(?<reference>[a-zA-Z0-9]{6,})"
    private const val merchant: String = "(?<merchant>[a-zA-Z0-9 ._&/@*\\-]+?)"
    // Order: bank-specific before generics; CC "spent at" rules before axis-upi-debit.
    val all: List<BankTransactionPattern> = listOf(
        // Bill-payment debit before generic debits so a named payment does not become a card spend.
        BankTransactionPattern(
            id = "generic-bill-payment",
            bankCode = null,
            bodyPattern = Regex(
                """$inr\s*$amount\s+bill\s+payment.*?(?:a/c|acct|account)\s*$instrument.*?\bto\s+$merchant(?:\s+on\b|\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            instrumentType = PaymentInstrumentType.UNKNOWN,
            merchantGroup = "merchant",
            confidenceBonus = 0.14
        ),
        // Amazon Pay wallet: the title identifies the wallet, and the completed-payment verb keeps
        // this above generic fallbacks.
        BankTransactionPattern(
            id = "amazon-pay-wallet-payment-successful",
            bankCode = "AMAZON",
            bodyPattern = Regex(
                """(?:\bamazon(?:\s+pay|\.(?:in|com))?\b.*?|(?=.*\bamazon(?:\s+pay|\.(?:in|com))?\b))(?:your\s+)?payment\s+of\s+$inr\s*$amount\s+to\s+(?!your\b)$merchant(?=\s+(?:was\s+)?successful(?:ly)?\b|\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.WALLET,
            instrumentType = PaymentInstrumentType.WALLET,
            merchantGroup = "merchant",
            confidenceBonus = 0.16
        ),
        BankTransactionPattern(
            id = "amazon-pay-wallet-was-paid-on",
            bankCode = "AMAZON",
            bodyPattern = Regex(
                """(?:\bamazon(?:\s+pay|\.(?:in|com))?\b.*?|(?=.*\bamazon(?:\s+pay|\.(?:in|com))?\b))$inr\s*$amount\s+was\s+paid\s+on\s+$merchant(?=\s+from\b|\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.WALLET,
            instrumentType = PaymentInstrumentType.WALLET,
            merchantGroup = "merchant",
            confidenceBonus = 0.16
        ),
        BankTransactionPattern(
            id = "hdfc-upi-debit",
            bankCode = "HDFC",
            bodyPattern = Regex(
                """$inr\s*$amount\s+(?:has\s+been\s+)?(?:debited|spent|paid).*?(?:a/c|acct|account|card)\s*$instrument?.*?upi[/-]$reference-$merchant(?:\.|,|;|$)""",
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
            id = "hdfc-credit-card-debit",
            bankCode = "HDFC",
            bodyPattern = Regex(
                """$inr\s*$amount\s+(?:is|has\s+been)\s+debited\s+from\s+your\s+hdfc\s+bank(?:\s+rupay)?\s+credit\s+card\s*(?:ending\s+(?:with\s+)?)?$instrument.*?(?:towards|\bto\b|\bat\b)\s*$merchant(?:\s+on|\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UNKNOWN,
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            confidenceBonus = 0.2
        ),
        BankTransactionPattern(
            id = "icici-neft-credit-info",
            bankCode = "ICICI",
            bodyPattern = Regex(
                """(?:a/c|acct|account)\s*$instrument\s+is\s+credited\s+with\s+$inr\s*$amount.*?\binfo\s*:\s*neft[-/](?<merchant>[a-zA-Z0-9 ._&/@*\-]+?)(?=\.?\s+(?:avl|available|bal)\b).*?\b(?:avl|available|bal)(?:\s+bal(?:ance)?)?(?:\s+is)?\s*:?\s*$inr\s*$balance""",
                options
            ),
            type = TransactionType.CREDIT,
            channel = TransactionChannel.NEFT,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            balanceGroup = "balance",
            confidenceBonus = 0.16
        ),
        BankTransactionPattern(
            id = "axis-upi-p2m-debit",
            bankCode = "AXIS",
            bodyPattern = Regex(
                """$inr\s*$amount\s+debited\s+from\s+(?:a/c|acct|account)(?:\s*no\.?)?\s*$instrument.*?\binfo\s*:\s*upi/p2m/$reference/$merchant(?:\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UPI,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            referenceGroup = "reference",
            confidenceBonus = 0.18
        ),
        // Trailing alternation: with "... on DATE ... Ref No N" capture the reference; otherwise the lookahead
        // just ends the merchant at "on" / punctuation / end so merchant-only alerts still match with a null reference.
        BankTransactionPattern(
            id = "sbi-credit-card-spent",
            bankCode = "SBI",
            bodyPattern = Regex(
                """$inr\s*$amount\s+spent\s+on\s+your\s+(?:add-on\s+)?sbi\s+credit\s+card\s+(?:ending\s+(?:with\s+)?|xx)$instrument\s+at\s*$merchant(?:\s+on\b.*?ref\s*no\.?\s*$reference|(?=\s+on\b|\.|,|;|$))""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.CARD,
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            referenceGroup = "reference",
            confidenceBonus = 0.2
        ),
        // Above axis-upi-debit: "spent … at MERCHANT" would otherwise mis-label Slice CC as Axis.
        BankTransactionPattern(
            id = "slice-credit-card-spent",
            bankCode = "SLICE",
            bodyPattern = Regex(
                """$inr\s*$amount\s+spent\s+on\s+your\s+credit\s+card\s+(?:ending\s+(?:with\s+)?)?$instrument\s+at\s*$merchant(?:\s+on\b.*?(?:upi\s+)?ref:?\s*$reference|(?=\s+on\b|\.|,|;|$))""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.CARD,
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            referenceGroup = "reference",
            confidenceBonus = 0.2
        ),
        // Slice app / Gmail body: "payment of ₹N to PAYEE" or "₹N paid to PAYEE" (name or VPA). Needs
        // "slice" before or after so other banks' "paid to" alerts are not coded SLICE.
        BankTransactionPattern(
            id = "slice-paid-to",
            bankCode = "SLICE",
            bodyPattern = Regex(
                """(?:\bslice\b.*?|(?=.*\bslice\b))(?:payment\s+of\s+)?$inr\s*$amount\s+(?:(?:was\s+|has\s+been\s+)?paid\s+)?to\s+(?!your\b)$merchant(?=\s+(?:via|using|on|from|is|was|has|successful(?:ly)?)\b|\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UPI,
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            merchantGroup = "merchant",
            confidenceBonus = 0.14
        ),
        // "You've spent ₹N at MERCHANT on slice".
        BankTransactionPattern(
            id = "slice-spent-at",
            bankCode = "SLICE",
            bodyPattern = Regex(
                """(?:\bslice\b.*?|(?=.*\bslice\b))\bspent\s+$inr\s*$amount\s+at\s+$merchant(?=\s+on\b|\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UNKNOWN,
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            merchantGroup = "merchant",
            confidenceBonus = 0.12
        ),
        // HDFC card SMS: "Spent Rs.N On HDFC Bank Card NNNN At MERCHANT On yyyy-MM-dd:HH:mm:ss".
        BankTransactionPattern(
            id = "hdfc-card-spent-on",
            bankCode = "HDFC",
            bodyPattern = Regex(
                """\bspent\s+$inr\s*$amount\s+on\s+hdfc\s+bank\s+(?:credit\s+)?card\s*$instrument\s+at\s+$merchant(?=\s+on\b|\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UNKNOWN,
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            confidenceBonus = 0.2
        ),
        // UPI AutoPay / mandate debit e-mails; payee is the first "to NAME" after the account.
        BankTransactionPattern(
            id = "upi-autopay-mandate-debit",
            bankCode = null,
            bodyPattern = Regex(
                """$inr\s*$amount\s+(?:has\s+been\s+|was\s+)?debited\s+from\s+your\s+(?:[a-z]+\s+bank\s+)?(?:a/c|acct|account)(?:\s*no\.?)?\s*$instrument\b.*?\b(?:auto\s*pay|mandate)\b(?:.*?\bto\s+(?!your\b)$merchant(?=\s+(?:please|for|via|on|ref|has|was|is)\b|\.|,|;|$))?""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UPI,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            confidenceBonus = 0.1
        ),
        // Slice Gmail subject line ("slice ₹60 spent on your credit card"), also one line of a
        // Gmail bundle: no card digits or merchant. Above axis-upi-debit so it is not coded AXIS.
        BankTransactionPattern(
            id = "slice-gmail-spent",
            bankCode = "SLICE",
            bodyPattern = Regex(
                """\bslice\b.*?$inr\s*$amount\s+spent\s+on\s+your\s+(?:slice\s+)?credit\s+card(?:\s+at\s+$merchant(?=\s+on\b|\.|,|;|$))?""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UNKNOWN,
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            merchantGroup = "merchant",
            confidenceBonus = 0.12
        ),
        // Above axis-upi-debit: Axis CC "spent … at MERCHANT" would otherwise match Axis UPI.
        BankTransactionPattern(
            id = "axis-credit-card-spent",
            bankCode = "AXIS",
            bodyPattern = Regex(
                """$inr\s*$amount\s+spent\s+on\s+your\s+axis\s+bank\s+credit\s+card\s+(?:ending\s+(?:with\s+)?)?$instrument\s+at\s*$merchant(?:\s+on\b.*?(?:upi\s+)?ref:?\s*$reference|(?=\s+on\b|\.|,|;|$))""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.CARD,
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            referenceGroup = "reference",
            confidenceBonus = 0.2
        ),
        BankTransactionPattern(
            id = "yes-upi-debit",
            bankCode = "YES",
            bodyPattern = Regex(
                """$inr\s*$amount\s+(?:has\s+been\s+)?(?:debited|spent|paid).*?(?:yes\s+bank).*?(?:a/c|acct|account|card)\s*$instrument?.*?(?:towards|via\s+upi\s+to|upi\s+to|\bto\b|\bat\b)\s*$merchant(?:\.|,|;|$|\s+upi)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UPI,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            confidenceBonus = 0.18
        ),
        BankTransactionPattern(
            id = "idfc-upi-debit",
            bankCode = "IDFC",
            bodyPattern = Regex(
                """$inr\s*$amount\s+(?:has\s+been\s+)?(?:debited|spent|paid).*?(?:idfc).*?(?:a/c|acct|account|card)\s*$instrument?.*?(?:via\s+upi\s+to|upi\s+to|\bto\b|\bat\b)\s*$merchant(?:\.|,|;|$|\s+upi)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UPI,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            confidenceBonus = 0.18
        ),
        BankTransactionPattern(
            id = "bob-upi-debit",
            bankCode = "BOB",
            bodyPattern = Regex(
                """$inr\s*$amount\s+(?:has\s+been\s+)?(?:debited|spent|paid).*?(?:bank\s+of\s+baroda|bob).*?(?:a/c|acct|account|card)\s*$instrument?.*?(?:for\s+upi[/-]|via\s+upi\s+to|upi\s+to|\bto\b|\bat\b)\s*$merchant(?:\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UPI,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            confidenceBonus = 0.18
        ),
        BankTransactionPattern(
            id = "pnb-upi-debit",
            bankCode = "PNB",
            bodyPattern = Regex(
                """$inr\s*$amount\s+(?:has\s+been\s+)?(?:debited|spent|paid).*?(?:pnb).*?(?:a/c|acct|account|card)\s*$instrument?.*?(?:towards|via\s+upi\s+to|upi\s+to|\bto\b|\bat\b)\s*$merchant(?:\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UPI,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            confidenceBonus = 0.18
        ),
        // Catch-all "amount debited … to/at X" (id kept for docs and stored rows). No forced bank or
        // channel: the sender header, then the body, names the bank; "UPI" in the text sets the channel.
        BankTransactionPattern(
            id = "axis-upi-debit",
            bankCode = null,
            bodyPattern = Regex(
                """$inr\s*$amount\s+(?:spent|debited|paid).*?(?:\bupi\s+to|\bto\b|\bat\b)\s*$merchant(?:\s+rrn\s*$reference|\s+on\b|\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UNKNOWN,
            merchantGroup = "merchant",
            referenceGroup = "reference",
            confidenceBonus = 0.18
        ),
        // Reference only when the text says "UPI Ref N"; otherwise just require "UPI" or "Ref" before to/at.
        BankTransactionPattern(
            id = "sbi-upi-debit",
            bankCode = "SBI",
            bodyPattern = Regex(
                """$inr\s*$amount\s+(?:transferred|debited|paid).*?(?:upi\s+ref\s*$reference|(?:upi|ref)).*?(?:\bto\b|\bat\b)\s*$merchant(?:\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UPI,
            merchantGroup = "merchant",
            referenceGroup = "reference",
            confidenceBonus = 0.18
        ),
        // ICICI masks UPI Info as "UPI-362xxxxx-2497-PAxxx-SH"; that is not a payee, so merchant stays null (`\s*+` is possessive: no backtracking past the lookahead).
        BankTransactionPattern(
            id = "icici-credit-card-used",
            bankCode = "ICICI",
            bodyPattern = Regex(
                """(?:icici\s+bank\s+)?credit\s+card\s*$instrument\s+has\s+been\s+used\s+for\s+a\s+transaction\s+of\s+$inr\s*$amount(?:.*?\binfo\s*:\s*+(?!upi-\S*?x{2})$merchant(?:\.|$))?""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.CARD,
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            instrumentGroup = "instrument",
            merchantGroup = "merchant",
            confidenceBonus = 0.18
        ),
        BankTransactionPattern(
            id = "icici-debit",
            bankCode = "ICICI",
            bodyPattern = Regex(
                """$inr\s*$amount\s+(?:debited|spent|paid).*?icici.*?(?:from|on).*?(?:(?:a/c|acct|account|card)\s*$instrument)?.*?(?:towards|\bat\b|\bto\b|\bfor\b)\s*$merchant(?:\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UNKNOWN,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            confidenceBonus = 0.16
        ),
        // GPay / PhonePe: "Paid ₹120 to MERCHANT" (verb-first; amount-first bank rules miss this).
        BankTransactionPattern(
            id = "generic-paid-to",
            bankCode = null,
            bodyPattern = Regex(
                """paid\s+$inr\s*$amount\s+to\s+$merchant(?:\s+using|\s+via|\s+from|\s+successfully|\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UPI,
            merchantGroup = "merchant",
            confidenceBonus = 0.1
        ),
        BankTransactionPattern(
            id = "kotak-upi-credit",
            bankCode = "KOTAK",
            bodyPattern = Regex(
                """received\s+$inr\s*$amount\s+in\s+your\s+kotak\s+bank\s+(?:ac|a/c|acct|account)\s*$instrument.*?from\s*$merchant(?:\s+on|\.|,|;|$)""",
                options
            ),
            type = TransactionType.CREDIT,
            channel = TransactionChannel.UPI,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            confidenceBonus = 0.16
        ),
        BankTransactionPattern(
            id = "kotak-upi-debit",
            bankCode = "KOTAK",
            bodyPattern = Regex(
                """$inr\s*$amount\s+(?:has\s+been\s+)?(?:debited|spent|paid).*?(?:kotak\s+bank).*?(?:ac|a/c|acct|account|card)\s*$instrument?.*?(?:towards|via\s+upi\s+to|upi\s+to|\bto\b|\bat\b)\s*$merchant(?:\.|,|;|$|\s+on\b|\s+upi|\s+ref)""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UPI,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            confidenceBonus = 0.18
        ),
        BankTransactionPattern(
            id = "slice-credit-card-repayment",
            bankCode = "SLICE",
            bodyPattern = Regex(
                """repayment\s+of\s+$inr\s*$amount\s+received\s+for\s+the\s+slice\s+credit\s+card""",
                options
            ),
            type = TransactionType.CREDIT,
            channel = TransactionChannel.UNKNOWN,
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            confidenceBonus = 0.2
        ),
        // Card-issuer email: "We've received your repayment of ₹N for the <Issuer> credit card". Often no digits;
        // capture then links it to the issuer's only active credit card.
        BankTransactionPattern(
            id = "card-issuer-repayment-received",
            bankCode = null,
            bodyPattern = Regex(
                """received\s+your\s+repayment\s+of\s+$inr\s*$amount\s+(?:for|towards)\s+(?:the\s+|your\s+)?.{0,40}?credit\s+card(?:\s+(?:ending\s+(?:with\s+)?)?$instrument)?""",
                options
            ),
            type = TransactionType.CREDIT,
            channel = TransactionChannel.UNKNOWN,
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            instrumentGroup = "instrument",
            confidenceBonus = 0.18
        ),
        // Bank SMS: "Online Payment of Rs.N vide Ref# R was credited to your card ending NNNN". Above generic-money-in.
        BankTransactionPattern(
            id = "credit-card-online-payment-credited",
            bankCode = null,
            bodyPattern = Regex(
                """payment\s+of\s+$inr\s*$amount\s+vide\s+ref\s*(?:no\.?|#)?\s*:?\s*$reference\s+(?:was|has\s+been|is)\s+credited\s+to\s+your\s+(?:credit\s+)?card\s+(?:ending\s+(?:with\s+)?|no\.?\s*)?$instrument""",
                options
            ),
            type = TransactionType.CREDIT,
            channel = TransactionChannel.UNKNOWN,
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            instrumentGroup = "instrument",
            referenceGroup = "reference",
            confidenceBonus = 0.18
        ),
        // Bill-payment app: "credit card payment was successful … Amount paid: ₹N … UTR: R". The same repayment
        // as the issuer/bank alert; capture keeps one credit per card + amount + IST day.
        BankTransactionPattern(
            id = "bill-app-card-payment-successful",
            bankCode = null,
            bodyPattern = Regex(
                """credit\s+card\s+payment\s+(?:was|is|has\s+been)\s+successful.*?amount\s+paid\s*(?:is|:)?\s*$inr\s*$amount(?:.*?\butr\s*(?:no\.?)?\s*:?\s*$reference)?""",
                options
            ),
            type = TransactionType.CREDIT,
            channel = TransactionChannel.UNKNOWN,
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            referenceGroup = "reference",
            confidenceBonus = 0.16
        ),
        // Bank app / wallet: "Your payment of Rs.N to <Issuer> CC BILLPAY was successful" pays a card bill from
        // a bank account: a bill_payment debit, not spend.
        BankTransactionPattern(
            id = "cc-billpay-debit",
            bankCode = null,
            bodyPattern = Regex(
                """payment\s+of\s+$inr\s*$amount\s+to\s+(?<merchant>[^.,;]*?\bcc\s*bill\s*pay\b[^.,;]*?)\s+(?:was|is|has\s+been)\s+successful(?:.*?\bref(?:erence)?\s*(?:no\.?|#|id)?\s*:?\s*$reference)?""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.UNKNOWN,
            merchantGroup = "merchant",
            referenceGroup = "reference",
            confidenceBonus = 0.16
        ),
        BankTransactionPattern(
            id = "credit-card-payment-received",
            bankCode = null,
            bodyPattern = Regex(
                """payment\s+of\s+$inr\s*$amount\s+received\s+towards\s+your\s+credit\s+card\s+(?:ending\s+(?:with\s+)?)?$instrument.*?available\s+limit\s+is\s+$inr\s*$balance""",
                options
            ),
            type = TransactionType.CREDIT,
            channel = TransactionChannel.UNKNOWN,
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            instrumentGroup = "instrument",
            balanceGroup = "balance",
            confidenceBonus = 0.18
        ),
        // "Refund of Rs…" before amount-then-refunded generics.
        BankTransactionPattern(
            id = "generic-refund-of",
            bankCode = null,
            bodyPattern = Regex(
                """refund\s+of\s+$inr\s*$amount\s+from\s*$merchant\s+has\s+been\s+successfully\s+processed.*?credit\s+card\s*$instrument""",
                options
            ),
            type = TransactionType.CREDIT,
            instrumentType = PaymentInstrumentType.CREDIT_CARD,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            confidenceBonus = 0.14
        ),
        // Refunds before generic money-in so "refund credited" is not treated as ordinary credit.
        BankTransactionPattern(
            id = "generic-refund",
            bankCode = null,
            bodyPattern = Regex(
                """$inr\s*$amount\s+(?:has\s+been\s+)?(?:refunded|reversed|credited\s+as\s+refund).*?(?:(?:a/c|acct|account|card)\s*$instrument)?.*?(?:(?:\bfrom\b|\bby\b|\bat\b|towards)\s*$merchant)?(?:\.|,|;|$|\s+upi|\s+ref|\s+on\b)""",
                options
            ),
            type = TransactionType.CREDIT,
            instrumentType = PaymentInstrumentType.UNKNOWN,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            confidenceBonus = 0.12
        ),
        // Requires "cashback" after the amount so ordinary "Rs.X credited" is not stolen.
        // One named group only — Java forbids duplicate (?<amount>) even across alternatives.
        BankTransactionPattern(
            id = "generic-cashback",
            bankCode = null,
            bodyPattern = Regex(
                """$inr\s*$amount\s+(?:cashback|as\s+cashback)""",
                options
            ),
            type = TransactionType.CREDIT,
            instrumentType = PaymentInstrumentType.UNKNOWN,
            instrumentGroup = "instrument",
            confidenceBonus = 0.12
        ),
        // HDFC-style "Cashback of Rs.N has been credited to your … Credit Card" (digits optional).
        BankTransactionPattern(
            id = "generic-cashback-of",
            bankCode = null,
            bodyPattern = Regex(
                """cashback\s+of\s+$inr\s*$amount""",
                options
            ),
            type = TransactionType.CREDIT,
            instrumentType = PaymentInstrumentType.UNKNOWN,
            instrumentGroup = "instrument",
            confidenceBonus = 0.12
        ),
        // Slice pots: "You transferred Rs.N from Emergency fund to slice xxNNNN savings".
        BankTransactionPattern(
            id = "slice-savings-transfer",
            bankCode = "SLICE",
            bodyPattern = Regex(
                """you\s+transferred\s+$inr\s*$amount\s+from\s+.+?\s+to\s+slice\s+$instrument\s+savings""",
                options
            ),
            type = TransactionType.TRANSFER,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            instrumentGroup = "instrument",
            confidenceBonus = 0.14
        ),
        // BHIM / verb-first: "Received INR X in your … account(XX) from …"
        BankTransactionPattern(
            id = "generic-received-in-account",
            bankCode = null,
            bodyPattern = Regex(
                """received\s+$inr\s*$amount\s+in\s+your\s+.*?(?:a/c|acct|account|ac)\(?\s*$instrument\)?(?:\s+from(?:\s+$merchant)?)?(?:\s*\([^)]*\))?(?:\.|,|;|$|\s+for\s+further|\s+upi)""",
                options
            ),
            type = TransactionType.CREDIT,
            channel = TransactionChannel.UPI,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            confidenceBonus = 0.1
        ),
        BankTransactionPattern(
            id = "sbi-imps-credit",
            bankCode = "SBI",
            bodyPattern = Regex(
                """(?:a/c|acct|account)(?:\s*no\.?)?\s*$instrument\s+is\s+credited\s+by\s+$inr\s*$amount.*-\s*$merchant\s+\(imps\s+ref#?\s*$reference""",
                options
            ),
            type = TransactionType.CREDIT,
            channel = TransactionChannel.IMPS,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            referenceGroup = "reference",
            confidenceBonus = 0.16
        ),
        // iMobile: "IMPS transferred Rs.N to your a/c XXNNNN at HH:mm a.m. on DATE. Ref R".
        BankTransactionPattern(
            id = "icici-imobile-imps-credit-email",
            bankCode = "ICICI",
            bodyPattern = Regex(
                """imps\s+transferred\s+$inr\s*$amount\s+to\s+your\s+(?:a/c|acct|account)\s*$instrument.*?\bref(?:erence)?\s*(?:no\.?|#|:)?\s*$reference""",
                options
            ),
            type = TransactionType.CREDIT,
            channel = TransactionChannel.IMPS,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            instrumentGroup = "instrument",
            referenceGroup = "reference",
            confidenceBonus = 0.16
        ),
        // iMobile: "IMPS payment of Rs.N towards NAME on DATE at HH:mm p.m. from your account XXNNNN".
        BankTransactionPattern(
            id = "icici-imobile-imps-debit-email",
            bankCode = "ICICI",
            bodyPattern = Regex(
                """imps\s+payment\s+of\s+$inr\s*$amount\s+towards\s*$merchant\s+on\s+.{1,80}?\s+from\s+your\s+.*?(?:a/c|acct|account)\s*$instrument.*?\btransaction\s+id\s+is\s*$reference""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.IMPS,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            referenceGroup = "reference",
            confidenceBonus = 0.16
        ),
        // Account-credit SMS: "A/c XXNNNN credited:Rs.N ... from NAME. Avl Bal: Rs.N".
        // ICICI salary/NEFT SMS omit "from NAME" and use "Info …" plus "Available Balance is Rs.N".
        BankTransactionPattern(
            id = "generic-account-credited-colon-rs",
            bankCode = null,
            bodyPattern = Regex(
                """(?:a/c|acct|account)\s*$instrument\s+credited\s*:\s*$inr\s*$amount(?:.*?\bfrom\s*$merchant(?=\s+(?:avl|available|bal)\b|[.,;]|$))?(?:.*?\b(?:avl|available|bal)(?:\s+bal(?:ance)?)?(?:\s+is)?\s*:?\s*$inr\s*$balance)?""",
                options
            ),
            type = TransactionType.CREDIT,
            channel = TransactionChannel.UNKNOWN,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            balanceGroup = "balance",
            confidenceBonus = 0.12
        ),
        // IMPS debit confirmation also names the receiving account; keep the first (debited) mask.
        BankTransactionPattern(
            id = "generic-acct-debited-with-credit",
            bankCode = null,
            bodyPattern = Regex(
                """(?:acct|a/c|account)\s*$instrument\s+debited\s+with\s+$inr\s*$amount.*?(?:&|and)\s*(?:acct|a/c|account)\s*[xX*•·\-\s]*[0-9]{3,6}\s+credited\b.*?\bimps\s*(?:ref(?:erence)?\s*(?:no\.?|#)?)?\s*:?\s*$reference""",
                options
            ),
            type = TransactionType.DEBIT,
            channel = TransactionChannel.IMPS,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            instrumentGroup = "instrument",
            referenceGroup = "reference",
            confidenceBonus = 0.12
        ),
        // SBI / CBoI: "A/c XXXXXX7310-credited by Rs.3000 … from NAME Ref No …"
        BankTransactionPattern(
            id = "generic-account-credited-by",
            bankCode = null,
            bodyPattern = Regex(
                """(?:a/c|acct|account)\s*$instrument\s*[-,]?\s*credited\s+by\s+$inr\s*$amount.*?(?:transfer\s+from|from)\s*$merchant\s+ref(?:\s*no\.?)?\s*$reference""",
                options
            ),
            type = TransactionType.CREDIT,
            channel = TransactionChannel.UPI,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            referenceGroup = "reference",
            confidenceBonus = 0.1
        ),
        BankTransactionPattern(
            id = "generic-account-credited-with",
            bankCode = null,
            bodyPattern = Regex(
                """(?:a/c|acct|account)\s*$instrument\s+(?:has\s+been\s+)?credited\s+with\s+$inr\s*$amount""",
                options
            ),
            type = TransactionType.CREDIT,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            instrumentGroup = "instrument",
            confidenceBonus = 0.08
        ),
        BankTransactionPattern(
            id = "generic-debit-towards",
            bankCode = null,
            bodyPattern = Regex(
                """$inr\s*$amount\s+(?:has\s+been\s+)?(?:debited|deducted|paid)\s+from\s+your\s+account\s+towards\s*$merchant(?:\.|,|;|$)""",
                options
            ),
            type = TransactionType.DEBIT,
            merchantGroup = "merchant",
            confidenceBonus = 0.08
        ),
        // ponytail: a/c|card mask required so “debited for mystery rail” stays unmatched.
        // Negative lookahead keeps Avl Bal bodies on generic-debit (first-win).
        BankTransactionPattern(
            id = "generic-debit-no-balance",
            bankCode = null,
            bodyPattern = Regex(
                """$inr\s*$amount\s+(?:has\s+been\s+)?(?:debited|deducted|spent|paid|withdrawn|transferred).*?(?:(?:a/c|acct|account|card)\s*$instrument).*?(?:(?:towards|\bto\b|\bat\b|\bfor\b)\s*$merchant)?(?:\.|,|;|$|\s+on\b|\s+upi|\s+ref)(?!.*(?:avl|available|\bbal\b))""",
                options
            ),
            type = TransactionType.DEBIT,
            instrumentType = PaymentInstrumentType.UNKNOWN,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            confidenceBonus = 0.05
        ),
        BankTransactionPattern(
            id = "generic-debit",
            bankCode = null,
            bodyPattern = Regex(
                """$inr\s*$amount\s+(?:has\s+been\s+)?(?:debited|deducted|spent|paid|withdrawn|transferred).*?(?:(?:a/c|acct|account|card)\s*$instrument)?.*?(?:avl|available|bal).*?$inr\s*$balance""",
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
                """$inr\s*$amount\s+(?:has\s+been\s+)?(?:credited|received|deposited).*?(?:(?:a/c|acct|account|card)\s*$instrument)?.*?(?:avl|available|bal).*?$inr\s*$balance""",
                options
            ),
            type = TransactionType.CREDIT,
            instrumentType = PaymentInstrumentType.UNKNOWN,
            instrumentGroup = "instrument",
            balanceGroup = "balance",
            confidenceBonus = 0.05
        ),
        // SBI NEFT credit e-mail: "Credited to Your A/c: XXNNNN Amount: INR N UTR No.: X Date: d/MM/yyyy Sent by: NAME".
        BankTransactionPattern(
            id = "sbi-neft-credit-email",
            bankCode = "SBI",
            bodyPattern = Regex(
                """credited\s+to\s+your\s+(?:a/c|acct|account)\s*(?:no\.?)?\s*:?\s*$instrument\s+amount\s*:?\s*$inr\s*$amount\s+utr\s*(?:no\.?)?\s*:?\s*$reference.*?\bsent\s+by\s*:?\s*$merchant(?=\s+sender\b|\s+ifsc\b|\.|,|;|$)""",
                options
            ),
            type = TransactionType.CREDIT,
            channel = TransactionChannel.NEFT,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            referenceGroup = "reference",
            confidenceBonus = 0.18
        ),
        // Navi / lending apps: "Received ₹N from NAME Deposited in your <Bank> account" (no digits).
        BankTransactionPattern(
            id = "received-from-deposited-in-bank",
            bankCode = null,
            bodyPattern = Regex(
                """received\s+$inr\s*$amount\s+from\s+$merchant\s+deposited\s+in(?:to)?\s+your\s+.{1,40}?\b(?:account|a/c)\b""",
                options
            ),
            type = TransactionType.CREDIT,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            merchantGroup = "merchant",
            confidenceBonus = 0.1
        ),
        BankTransactionPattern(
            id = "sbi-neft-credit",
            bankCode = "SBI",
            bodyPattern = Regex(
                """$inr\s*$amount\s+credited\s+to\s+your\s+(?:a/c|acct|account)\s*(?:no\.?)?\s*$instrument.*?neft.*?utr\s*$reference\s+by\s*$merchant(?:\.|,|;|$|\s+info)""",
                options
            ),
            type = TransactionType.CREDIT,
            channel = TransactionChannel.NEFT,
            instrumentType = PaymentInstrumentType.ACCOUNT,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            referenceGroup = "reference",
            confidenceBonus = 0.16
        ),
        // Money-in without available-balance (salary / UPI credit alerts often omit bal).
        BankTransactionPattern(
            id = "generic-money-in",
            bankCode = null,
            bodyPattern = Regex(
                """$inr\s*$amount\s+(?:has\s+been\s+)?(?:credited|received|deposited).*?(?:(?:a/c|acct|account|card)(?:\s*no\.?)?\s*$instrument).*?(?:(?:from|by)\s*$merchant)?(?:\.|,|;|$|\s+upi|\s+ref|\s+on\b)""",
                options
            ),
            type = TransactionType.CREDIT,
            instrumentType = PaymentInstrumentType.UNKNOWN,
            merchantGroup = "merchant",
            instrumentGroup = "instrument",
            confidenceBonus = 0.04
        )
    )
}
