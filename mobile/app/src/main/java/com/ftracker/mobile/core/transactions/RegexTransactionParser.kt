package com.ftracker.mobile.core.transactions

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import java.util.Locale

class RegexTransactionParser(
    private val patterns: List<BankTransactionPattern> = IndianBankTransactionPatterns.all
) {
    fun parse(input: TransactionAlertInput): ParsedTransaction? {
        return parseResult(input).transaction
    }

    fun parseResult(input: TransactionAlertInput): TransactionParseResult {
        val prepared: PreparedText = prepareText(input)
        val rawText: String = prepared.normalizedText
        val statement: ParsedStatement? = parseStatement(input, rawText)
        if (statement != null) {
            return TransactionParseResult(
                normalizedText = rawText,
                isFinancialCandidate = true,
                transaction = null,
                statement = statement,
                alertKind = AlertKind.STATEMENT,
                isTruncated = prepared.isTruncated
            )
        }
        // "Ignore if paid" would otherwise keep an EMI-conversion promo as a finance candidate.
        if (emiConversionPromo.containsMatchIn(rawText)) {
            return TransactionParseResult(
                normalizedText = rawText,
                isFinancialCandidate = false,
                transaction = null,
                noiseReason = NoiseReason.PROMO,
                isTruncated = prepared.isTruncated
            )
        }
        if (infoAlertPattern.containsMatchIn(rawText)) {
            return TransactionParseResult(
                normalizedText = rawText,
                isFinancialCandidate = false,
                transaction = null,
                alertKind = AlertKind.INFO,
                isTruncated = prepared.isTruncated
            )
        }
        val hasAccountMask: Boolean = instrumentSignal.containsMatchIn(rawText)
        val isTrustedBankSender: Boolean = NoiseClassifier.isTrustedBankSender(input)
        val lowerText: String = rawText.lowercase(Locale.US)
        val hasCompletedPayment: Boolean = completedPaymentVerbPattern.containsMatchIn(lowerText)
        val noiseReason: NoiseReason? = NoiseClassifier.vetoReason(
            input = input,
            text = rawText,
            hasAccountMask = hasAccountMask,
            hasCompletedPayment = hasCompletedPayment
        )
        if (noiseReason != null) {
            return TransactionParseResult(
                normalizedText = rawText,
                isFinancialCandidate = false,
                transaction = null,
                noiseReason = noiseReason
            )
        }
        val hasRegularTransactionSignal: Boolean = hasTransactionSignal(
            text = rawText,
            allowPromotionalSignals = hasAccountMask || isTrustedBankSender,
            hasCompletedPayment = hasCompletedPayment
        )
        val hasTrustedUnparsedSignal: Boolean = isTrustedBankSender &&
            NoiseClassifier.labelReason(rawText) != NoiseReason.OTP &&
            !ignoreSignals.any { signal -> lowerText.contains(signal) } &&
            !trustedZeroAmountSignal.containsMatchIn(rawText) &&
            (hindiMoneyWordSignal.containsMatchIn(rawText) && trustedAmountSignal.containsMatchIn(rawText) ||
                foreignAmountSignal.containsMatchIn(rawText) &&
                (strongTransactionVerbPattern.containsMatchIn(lowerText) || paymentWordSignal.containsMatchIn(rawText)))
        if (!hasRegularTransactionSignal && !hasTrustedUnparsedSignal) {
            val noiseReason: NoiseReason? = NoiseClassifier.labelReason(rawText)
                ?: if (input.isBundleLine) NoiseReason.BUNDLE_LINE else null
            return TransactionParseResult(
                normalizedText = rawText,
                isFinancialCandidate = false,
                transaction = null,
                noiseReason = noiseReason
            )
        }
        val matchedPattern: Pair<BankTransactionPattern, MatchResult>? = patterns
            .firstNotNullOfOrNull { pattern -> pattern.bodyPattern.find(rawText)?.let { pattern to it } }
        val transaction: ParsedTransaction? = matchedPattern?.let { value ->
            buildTransaction(input, rawText, value.first, value.second, prepared.isTruncated)
        }
        return TransactionParseResult(
            normalizedText = rawText,
            isFinancialCandidate = true,
            transaction = transaction
        )
    }

    private fun parseStatement(input: TransactionAlertInput, rawText: String): ParsedStatement? {
        if (emiConversionPromo.containsMatchIn(rawText)) {
            return null
        }
        val match: MatchResult = statementPatterns
            .firstNotNullOfOrNull { pattern -> pattern.find(rawText) }
            ?: return null
        val totalDueMinor: Long = parseAmountMinor(match.groups["total"]?.value.orEmpty()) ?: return null
        val minimumDueMinor: Long? = minimumDuePattern.find(rawText)
            ?.groups
            ?.get("min")
            ?.value
            ?.let { value -> parseAmountMinor(value) }
        val dueDateEpochMs: Long = parseStatementDateEpochMs(match.groups["due"]?.value.orEmpty()) ?: return null
        val lastDigits: String? = match.readGroup("digits")?.digitsOnly()?.takeLast(INSTRUMENT_LAST_DIGITS_LENGTH)
            ?: extractInstrumentText(rawText)?.digitsOnly()?.takeLast(INSTRUMENT_LAST_DIGITS_LENGTH)
        val bankCode: String? = resolveBankCode(patternBankCode = null, input = input, rawText = rawText).first
        return ParsedStatement(
            sourceBankCode = bankCode,
            lastDigits = lastDigits,
            totalDueMinor = totalDueMinor,
            minimumDueMinor = minimumDueMinor,
            dueDateEpochMs = dueDateEpochMs,
            statementDateEpochMs = findStatementDateEpochMs(input, rawText, dueDateEpochMs),
            confidence = 0.85,
            rawText = rawText
        )
    }

    // A printed "statement date …" / "generated on …" wins; "is (now) generated" means the post day.
    // Kept only when it falls on or before the due date and within a plausible cycle gap.
    private fun findStatementDateEpochMs(input: TransactionAlertInput, rawText: String, dueDateEpochMs: Long): Long? {
        val printed: Long? = statementDatePattern.find(rawText)
            ?.groups
            ?.get("stmt")
            ?.value
            ?.let { value -> parseStatementDateEpochMs(value) }
        val candidate: Long = printed
            ?: if (generatedSignal.containsMatchIn(rawText)) {
                java.time.Instant.ofEpochMilli(input.postedAtEpochMs).atZone(IST).toLocalDate()
                    .atStartOfDay(IST).toInstant().toEpochMilli()
            } else {
                return null
            }
        val isPlausible: Boolean = candidate <= dueDateEpochMs &&
            dueDateEpochMs - candidate <= MAX_STATEMENT_TO_DUE_MS
        return candidate.takeIf { isPlausible }
    }

    /** Statement and due dates are calendar days, stored at IST start of day. */
    private fun parseStatementDateEpochMs(value: String): Long? {
        val cleaned: String = value.trim()
            .replace(ordinalSuffix, "$1")
            .replace(sept, "Sep")
            .replace(monthDot, "")
            .replace(whitespace, " ")
        for (formatter in statementDateFormatters) {
            val parsed: java.time.LocalDate? = runCatching {
                java.time.LocalDate.parse(cleaned, formatter)
            }.getOrNull()
            if (parsed != null) {
                return parsed.atStartOfDay(IST).toInstant().toEpochMilli()
            }
        }
        return null
    }

    private fun buildTransaction(
        input: TransactionAlertInput,
        rawText: String,
        pattern: BankTransactionPattern,
        matchResult: MatchResult,
        isTruncated: Boolean = false
    ): ParsedTransaction? {
        val amountText: String = matchResult.readGroup(pattern.amountGroup) ?: return null
        val amountMinor: Long = parseAmountMinor(amountText) ?: return null
        val balanceMinor: Long? = pattern.balanceGroup?.let { group -> matchResult.readGroup(group) }
            ?.let { value -> parseAmountMinor(value) }
        val instrumentText: String? = pattern.instrumentGroup?.let { group -> matchResult.readGroup(group) }
            ?: extractInstrumentText(rawText)
        val channel: TransactionChannel = resolveChannel(pattern.channel, rawText)
        val reference: String? = pattern.referenceGroup?.let { group -> matchResult.readGroup(group) }?.cleanToken()
            ?: if (channel in setOf(TransactionChannel.IMPS, TransactionChannel.NEFT, TransactionChannel.UPI)) {
                transferReference.find(rawText)?.groupValues?.get(1)?.takeIf { value -> value.any(Char::isDigit) }
            } else null
        val merchantText: String? = pattern.merchantGroup?.let { group -> matchResult.readGroup(group) }
            ?: CounterpartyNameExtractor.extract(rawText, pattern.type)
        val merchantName: String? = merchantText?.cleanMerchantName()
        val instrument: PaymentInstrument = PaymentInstrument(
            type = resolveInstrumentType(pattern.instrumentType, rawText),
            lastDigits = instrumentText?.digitsOnly()?.takeLast(INSTRUMENT_LAST_DIGITS_LENGTH)
        )
        val occurredAt: Pair<Long, Boolean>? = parseOccurredAt(rawText, input.postedAtEpochMs)
        val bank: Pair<String?, Boolean> = resolveBankCode(pattern.bankCode, input, rawText)
        val counterpartyAccountMask: String? = Regex(
            """(?i)(?:&|\bto)\s+(?:[a-z]+\s+bank\s+)?(?:a/?c|acct|account)[^0-9]{0,12}([0-9]{3,4})\b"""
        ).find(rawText)?.groupValues?.get(1)?.let { digits -> "XX$digits" }
        val confidence: Double = calculateConfidence(pattern, bank.second, merchantName, instrument.lastDigits, reference, balanceMinor)
        val reasons: Set<ParseConfidenceReason> = calculateConfidenceReasons(
            pattern = pattern,
            isBankTrusted = bank.second,
            merchantName = merchantName,
            instrumentLastDigits = instrument.lastDigits,
            reference = reference,
            isChatSource = input.sourcePackage.contains("chat", ignoreCase = true),
            isTruncated = isTruncated
        )
        return ParsedTransaction(
            sourceId = input.sourceId,
            sourceBankCode = bank.first,
            type = pattern.type,
            amountMinor = amountMinor,
            currencyCode = pattern.currencyCode,
            channel = channel,
            instrument = instrument,
            merchantName = merchantName,
            reference = reference,
            availableBalanceMinor = balanceMinor,
            confidence = confidence,
            confidenceReasons = reasons,
            confidenceBand = parseConfidenceBand(confidence),
            rawText = rawText,
            occurredAtEpochMs = occurredAt?.first,
            isTimeUnknown = occurredAt?.second == true,
            counterpartyAccountMask = counterpartyAccountMask
        )
    }

    private data class OccurredParts(
        val dateToken: String,
        val hour: String?,
        val minute: String?,
        val second: String?,
        val meridiem: String?
    )

    private fun parseOccurredAt(rawText: String, postedAtEpochMs: Long): Pair<Long, Boolean>? {
        OCCURRED_ON_ISO.find(rawText)?.let { iso ->
            val values: List<String> = iso.groupValues
            val parsed: java.time.LocalDateTime? = runCatching {
                java.time.LocalDate.parse(values[1]).atTime(
                    values[2].toInt(), values[3].toInt(), values[4].toIntOrNull() ?: 0
                )
            }.getOrNull()
            if (parsed != null) {
                return parsed.atZone(IST).toInstant().toEpochMilli() to false
            }
        }
        val occurredParts: OccurredParts = extractOccurredParts(rawText) ?: return null
        val postedDate: java.time.LocalDate =
            java.time.Instant.ofEpochMilli(postedAtEpochMs).atZone(IST).toLocalDate()
        val localDate: java.time.LocalDate = parseOccurredLocalDate(occurredParts.dateToken, postedDate) ?: return null
        val time: java.time.LocalTime? = parseOccurredTime(occurredParts)
        if (time == null && postedAtEpochMs > 0L && localDate == postedDate) {
            // Date-only alert from the same IST day it was posted: the post time is the best time we have.
            return postedAtEpochMs to false
        }
        val zoned: java.time.ZonedDateTime =
            time?.let { value -> localDate.atTime(value).atZone(IST) }
                ?: localDate.atStartOfDay(IST)
        return zoned.toInstant().toEpochMilli() to (time == null)
    }

    private fun extractOccurredParts(rawText: String): OccurredParts? {
        val timeBeforeDate: MatchResult? = OCCURRED_TIME_BEFORE_DATE.find(rawText)
        if (timeBeforeDate != null) {
            return readNamedOccurredParts(timeBeforeDate)
        }
        val onDate: MatchResult? = OCCURRED_ON_DATE.find(rawText)
        if (onDate != null) {
            return readNamedOccurredParts(onDate)
        }
        val dateLabel: MatchResult = OCCURRED_DATE_LABEL.find(rawText) ?: return null
        return OccurredParts(
            dateToken = dateLabel.groupValues[1].trim(),
            hour = dateLabel.groupValues[2].takeIf { value -> value.isNotBlank() },
            minute = dateLabel.groupValues[3].takeIf { value -> value.isNotBlank() },
            second = dateLabel.groupValues[4].takeIf { value -> value.isNotBlank() },
            meridiem = null
        )
    }

    private fun readNamedOccurredParts(match: MatchResult): OccurredParts? {
        val dateToken: String = match.groups["date"]?.value?.trim() ?: return null
        return OccurredParts(
            dateToken = dateToken,
            hour = match.groups["hour"]?.value,
            minute = match.groups["minute"]?.value,
            second = match.groups["second"]?.value,
            meridiem = match.groups["meridiem"]?.value
        )
    }

    private fun parseOccurredTime(parts: OccurredParts): java.time.LocalTime? {
        val rawHour: Int = parts.hour?.toIntOrNull() ?: return null
        val minute: Int = parts.minute?.toIntOrNull() ?: return null
        val meridiem: String? = parts.meridiem?.lowercase(Locale.US)?.replace(".", "")
        if (meridiem != null && rawHour !in 1..12) {
            return null
        }
        val hour: Int = when (meridiem) {
            "am" -> if (rawHour == 12) 0 else rawHour
            "pm" -> if (rawHour == 12) 12 else rawHour + 12
            else -> rawHour
        }
        val second: Int = parts.second?.toIntOrNull() ?: 0
        return runCatching { java.time.LocalTime.of(hour, minute, second) }.getOrNull()
    }

    private fun parseOccurredLocalDate(
        token: String,
        postedDate: java.time.LocalDate
    ): java.time.LocalDate? {
        val trimmed: String = token.trim()
        for (formatter in occurredDateFormatters) {
            val parsed: java.time.LocalDate? = runCatching {
                java.time.LocalDate.parse(trimmed, formatter)
            }.getOrNull()
            if (parsed != null) {
                return parsed
            }
        }
        for (pattern in occurredYearlessPatterns) {
            val formatter: java.time.format.DateTimeFormatter =
                java.time.format.DateTimeFormatterBuilder()
                    .parseCaseInsensitive()
                    .appendPattern(pattern)
                    .parseDefaulting(java.time.temporal.ChronoField.YEAR, postedDate.year.toLong())
                    .toFormatter(Locale.ENGLISH)
            val parsed: java.time.LocalDate? = runCatching {
                java.time.LocalDate.parse(trimmed, formatter)
            }.getOrNull()
            if (parsed != null) {
                return if (parsed.isAfter(postedDate)) {
                    parsed.minusYears(1)
                } else {
                    parsed
                }
            }
        }
        return null
    }

    private fun normalizeText(title: String, text: String): String {
        val collapsed: String = listOf(title, text)
            .filter { value -> value.isNotBlank() }
            .joinToString(" ")
            .replace(ZERO_WIDTH, "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return Normalizer.normalize(collapsed, Normalizer.Form.NFKC)
    }

    private data class PreparedText(
        val normalizedText: String,
        val isTruncated: Boolean
    )

    private fun prepareText(input: TransactionAlertInput): PreparedText {
        val sourceText: String = input.text.ifBlank { input.title }
        val beforeFooter: String = emailFooterMarkers.find(sourceText)
            ?.let { match -> sourceText.substring(0, match.range.first) }
            ?: sourceText
        val isTruncated: Boolean =
            sourceText.length >= 1000 ||
            sourceText.trimEnd().endsWith("…") ||
            sourceText.trimEnd().endsWith("...")
        return PreparedText(
            normalizedText = normalizeText(input.title, beforeFooter),
            isTruncated = isTruncated
        )
    }

    private fun hasTransactionSignal(
        text: String,
        allowPromotionalSignals: Boolean,
        hasCompletedPayment: Boolean
    ): Boolean {
        val lowerText: String = text.lowercase(Locale.US)
        if (ignoreSignals.any { signal -> lowerText.contains(signal) }) {
            return false
        }
        val hasAmount: Boolean = amountSignal.containsMatchIn(lowerText)
        if (!hasAmount || zeroAmountSignal.containsMatchIn(lowerText)) {
            return false
        }
        val hasStrongVerb: Boolean = strongTransactionVerbPattern.containsMatchIn(lowerText)
        if (!hasStrongVerb) {
            return false
        }
        if (!allowPromotionalSignals && NoiseClassifier.hasHardPromotionalSignal(lowerText)) {
            return false
        }
        val hasSoftPromo: Boolean = NoiseClassifier.hasSoftPromotionalSignal(lowerText)
        return allowPromotionalSignals || !hasSoftPromo || hasCompletedPayment
    }

    private fun parseAmountMinor(value: String): Long? {
        return parseAmountMinorValue(value)
    }

    private val transferReference: Regex = Regex(
        """\b(?:UTR|Ref(?:erence)?)\b(?:\s+(?:No\.?|number))?(?:\s+is)?(?:\s*[:#-]\s*|\s+)([A-Z0-9]{6,})\b""",
        RegexOption.IGNORE_CASE
    )

    private fun resolveChannel(defaultChannel: TransactionChannel, text: String): TransactionChannel {
        if (defaultChannel == TransactionChannel.CARD && explicitUpiSignal.containsMatchIn(text)) {
            return TransactionChannel.UPI
        }
        if (defaultChannel != TransactionChannel.UNKNOWN) {
            return defaultChannel
        }
        val lowerText: String = text.lowercase(Locale.US)
        return channelRules.firstOrNull { rule -> rule.pattern.containsMatchIn(lowerText) }?.channel
            ?: TransactionChannel.UNKNOWN
    }

    private fun resolveInstrumentType(defaultType: PaymentInstrumentType, text: String): PaymentInstrumentType {
        if (defaultType != PaymentInstrumentType.UNKNOWN) {
            return defaultType
        }
        val lowerText: String = text.lowercase(Locale.US)
        return when {
            lowerText.contains("a/c") || lowerText.contains("acct") -> PaymentInstrumentType.ACCOUNT
            lowerText.contains("credit card") -> PaymentInstrumentType.CREDIT_CARD
            lowerText.contains("debit card") -> PaymentInstrumentType.DEBIT_CARD
            lowerText.contains("card") -> PaymentInstrumentType.CARD
            lowerText.contains("wallet") -> PaymentInstrumentType.WALLET
            lowerText.contains("account") -> PaymentInstrumentType.ACCOUNT
            else -> PaymentInstrumentType.UNKNOWN
        }
    }

    /**
     * Bank for a parsed alert, and whether it earns the bank confidence bonus.
     * Order: a trusted sender (an SMS DLT-style header in the title, or any title from an SMS or
     * email app) wins, even over a pattern's own bank; then the pattern's bank; then an
     * untrusted title, the app package, and the body, skipping a bank named on the payee side
     * ("to AXIS MUTUAL FUND"). When the sender and the pattern disagree, the sender is kept
     * and the bonus is dropped.
     */
    private fun resolveBankCode(
        patternBankCode: String?,
        input: TransactionAlertInput,
        rawText: String
    ): Pair<String?, Boolean> {
        val sender: SenderMatch? = SenderRegistry.resolve(input.title, input.sourcePackage)
        val titleBank: String? = sender?.bankCode
        val isSenderTitle: Boolean = sender?.isTrusted == true
        if (titleBank != null && isSenderTitle) {
            return titleBank to (patternBankCode == null || patternBankCode == titleBank)
        }
        if (patternBankCode != null) {
            return patternBankCode to true
        }
        val fallback: String? = titleBank
            ?: SenderRegistry.bankInText(input.sourcePackage.replace('.', ' '), skipPayeeSide = false)
            ?: SenderRegistry.bankInText(rawText, skipPayeeSide = true)
        return fallback to false
    }

    private fun extractInstrumentText(text: String): String? {
        return instrumentSignal.find(text)?.groups?.get(INSTRUMENT_SIGNAL_GROUP_INDEX)?.value
    }

    private fun calculateConfidence(
        pattern: BankTransactionPattern,
        isBankTrusted: Boolean,
        merchantName: String?,
        instrumentLastDigits: String?,
        reference: String?,
        balanceMinor: Long?
    ): Double {
        var confidence: Double = BASE_CONFIDENCE + pattern.confidenceBonus
        if (isBankTrusted) confidence += BANK_CONFIDENCE_BONUS
        if (merchantName != null) confidence += MERCHANT_CONFIDENCE_BONUS
        if (instrumentLastDigits != null) confidence += INSTRUMENT_CONFIDENCE_BONUS
        if (reference != null) confidence += REFERENCE_CONFIDENCE_BONUS
        if (balanceMinor != null) confidence += BALANCE_CONFIDENCE_BONUS
        return confidence.coerceAtMost(MAX_CONFIDENCE)
    }

    private fun calculateConfidenceReasons(
        pattern: BankTransactionPattern,
        isBankTrusted: Boolean,
        merchantName: String?,
        instrumentLastDigits: String?,
        reference: String?,
        isChatSource: Boolean,
        isTruncated: Boolean
    ): Set<ParseConfidenceReason> {
        val reasons: MutableSet<ParseConfidenceReason> = mutableSetOf()
        if (isBankTrusted) reasons += ParseConfidenceReason.TRUSTED_SENDER
        if (instrumentLastDigits != null) {
            reasons += ParseConfidenceReason.DIGITS_PRESENT
            if (instrumentLastDigits.length == 3) reasons += ParseConfidenceReason.DIGITS_3
        }
        if (merchantName != null) {
            reasons += ParseConfidenceReason.PAYEE_FROM_PATTERN
            reasons += ParseConfidenceReason.PAYEE_CLEANED
        }
        if (reference != null) reasons += ParseConfidenceReason.REFERENCE
        if (pattern.confidenceBonus == 0.0) reasons += ParseConfidenceReason.GENERIC_PATTERN
        if (isChatSource) reasons += ParseConfidenceReason.CHAT_SOURCE
        if (isTruncated) reasons += ParseConfidenceReason.TRUNCATED
        return reasons
    }

    private fun MatchResult.readGroup(name: String): String? {
        return try {
            groups[name]?.value?.takeIf { value -> value.isNotBlank() }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun String.cleanMerchantName(): String? {
        val bounded: String = replace(MERCHANT_TRAILING_BOILERPLATE, "")
        val cleaned: String = MerchantNames.stripGatewayPrefix(bounded.trim()).trim('.', ',', ';', '-', ' ')
        if (cleaned.length < MIN_MERCHANT_LENGTH || cleaned.length > MAX_MERCHANT_LENGTH) {
            return null
        }
        return cleaned
    }

    private fun String.cleanToken(): String? {
        return trim().trim('.', ',', ';', '-').takeIf { value -> value.isNotBlank() }
    }

    private fun String.digitsOnly(): String {
        return filter { char -> char.isDigit() }
    }

    private data class ChannelRule(
        val keyword: String,
        val channel: TransactionChannel
    ) {
        // Whole word: "possible" / "post" are not POS; "upi/123" still matches.
        val pattern: Regex = Regex("\\b$keyword\\b")
    }

    companion object {
        private const val MIN_MERCHANT_LENGTH: Int = 2
        private const val INSTRUMENT_LAST_DIGITS_LENGTH: Int = 4
        private const val BASE_CONFIDENCE: Double = 0.55
        private const val BANK_CONFIDENCE_BONUS: Double = 0.1
        private const val MERCHANT_CONFIDENCE_BONUS: Double = 0.08
        private const val INSTRUMENT_CONFIDENCE_BONUS: Double = 0.05
        private const val REFERENCE_CONFIDENCE_BONUS: Double = 0.05
        private const val BALANCE_CONFIDENCE_BONUS: Double = 0.04
        private const val MAX_CONFIDENCE: Double = 0.95
        private val MINOR_UNIT_MULTIPLIER: BigDecimal = BigDecimal("100")
        internal fun parseAmountMinorValue(value: String): Long? {
            return value.replace(",", "")
                .toBigDecimalOrNull()
                ?.multiply(MINOR_UNIT_MULTIPLIER)
                ?.setScale(0, RoundingMode.HALF_UP)
                ?.longValueExact()
        }
        internal fun hasOnlyForeignAmount(text: String): Boolean {
            return foreignAmountSignal.containsMatchIn(text) && !amountSignal.containsMatchIn(text)
        }
        private val amountSignal: Regex = Regex(
            """(?:₹|\b(?:rs\.?|inr))\s*[0-9,]+(?:\.[0-9]{1,2})?""",
            RegexOption.IGNORE_CASE
        )
        private val trustedAmountSignal: Regex = Regex(
            """(?:₹|\b(?:rs\.?|inr|usd|eur|gbp|cad|aud|sgd|aed|jpy|chf|nzd))\s*[0-9,]+(?:\.[0-9]{1,2})?|\b[0-9,]+(?:\.[0-9]{1,2})?\s*(?:usd|eur|gbp|cad|aud|sgd|aed|jpy|chf|nzd)\b""",
            RegexOption.IGNORE_CASE
        )
        private val trustedZeroAmountSignal: Regex = Regex(
            """(?:₹|\b(?:rs\.?|inr|usd|eur|gbp|cad|aud|sgd|aed|jpy|chf|nzd))\s*0+(?:\.0+)?\b|\b0+(?:\.0+)?\s*(?:usd|eur|gbp|cad|aud|sgd|aed|jpy|chf|nzd)\b""",
            RegexOption.IGNORE_CASE
        )
        private val foreignAmountSignal: Regex = Regex(
            """\b(?:usd|eur|gbp|cad|aud|sgd|aed|jpy|chf|nzd)\s*[0-9]|\b[0-9,]+(?:\.[0-9]{1,2})?\s*(?:usd|eur|gbp|cad|aud|sgd|aed|jpy|chf|nzd)\b""",
            RegexOption.IGNORE_CASE
        )
        private val paymentWordSignal: Regex = Regex("""\bpayment\b""", RegexOption.IGNORE_CASE)
        private val hindiMoneyWordSignal: Regex = Regex("""भुगतान|डेबिट|क्रेडिट|जमा|निकाल""")
        private val zeroAmountSignal: Regex = Regex(
            """(?:₹|\b(?:rs\.?|inr))\s*0+(?:\.0+)?\b""",
            RegexOption.IGNORE_CASE
        )
        private val ignoreSignals: List<String> = listOf(
            "has failed"
        )
        private val instrumentSignal: Regex = Regex(
            """(?:ending\s+(?:with\s+)?|(?:a/c|acct|account|card)(?:\s*no\.?)?\s*[:#]?\s*)([xX*•·\-]{0,8}\s*[0-9]{3,6})""",
            RegexOption.IGNORE_CASE
        )
        private val emailFooterMarkers: Regex = Regex(
            """(?i)(?:if you are unable to view|(?:\*terms|terms and conditions)|call.{0,40}for dispute|this is a system generated|_{3,})"""
        )
        private val infoAlertPattern: Regex = Regex(
            """(?i)\b(?:refund initiated|refund has been initiated|refund.{0,80}initiated|rrn for refund|payment failed|has failed|mandate request|mandate (?:failed|cancelled|canceled)|sip|gift card|order (?:cancelled|canceled)|refund is initiated)\b"""
        )
        private const val INSTRUMENT_SIGNAL_GROUP_INDEX: Int = 1
        private val IST: java.time.ZoneId = java.time.ZoneId.of("Asia/Kolkata")
        private const val MAX_STATEMENT_TO_DUE_MS: Long = 62L * 24L * 60L * 60L * 1000L
        private const val MONTH_NAME: String =
            """(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]{0,6}\.?"""
        private const val ORDINAL: String = """(?:st|nd|rd|th)?"""
        // ISO, "December 13, 2026", "13 Dec 2026" / "22nd November, 2026" / "15-Aug-2026", "28/03/2026".
        private fun dateToken(group: String): String =
            """(?<$group>\d{4}-\d{2}-\d{2}|$MONTH_NAME\s+\d{1,2}$ORDINAL,?\s+\d{4}|\d{1,2}$ORDINAL[-/\s]$MONTH_NAME,?[-/\s]+\d{2,4}|\d{1,2}[-/]\d{1,2}[-/]\d{2,4})"""
        private val dueDateToken: String = dateToken("due")
        private val ordinalSuffix: Regex = Regex("""(\d)(?:st|nd|rd|th)\b""", RegexOption.IGNORE_CASE)
        private val sept: Regex = Regex("""\bsept\b""", RegexOption.IGNORE_CASE)
        private val monthDot: Regex = Regex("""(?<=[A-Za-z])\.""")
        private val whitespace: Regex = Regex("""\s+""")
        private val statementDateFormatters: List<java.time.format.DateTimeFormatter> = listOf(
            "d MMM yyyy", "d MMM, yyyy", "d MMM yy", "d MMMM yyyy", "d MMMM, yyyy", "d MMMM yy",
            "d-MMM-yyyy", "d-MMM-yy", "d-MMMM-yyyy",
            "MMMM d, yyyy", "MMM d, yyyy", "MMMM d yyyy", "MMM d yyyy",
            "yyyy-MM-dd",
            "d/MM/yyyy", "d/MM/yy", "d/M/yyyy", "d-MM-yyyy", "d-MM-yy", "d-M-yyyy"
        ).map { pattern ->
            java.time.format.DateTimeFormatterBuilder()
                .parseCaseInsensitive()
                .appendPattern(pattern)
                .toFormatter(Locale.ENGLISH)
        }
        private val statementDatePattern: Regex = Regex(
            """(?:statement\s+date|generated\s+on)\s*(?:is|:)?\s*${dateToken("stmt")}""",
            RegexOption.IGNORE_CASE
        )
        private val generatedSignal: Regex = Regex(
            """\b(?:is|has\s+been|was)\s+(?:now\s+)?generated\b""",
            RegexOption.IGNORE_CASE
        )
        // "Bill of Rs.N as on … is eligible for conversion to EMI" is an offer, not a bill.
        private val emiConversionPromo: Regex = Regex(
            """\beligible\s+for\s+(?:conversion\s+(?:in)?to\s+)?(?:easy\s+|smart\s*)?emis?\b""",
            RegexOption.IGNORE_CASE
        )
        private const val totalAmountToken: String =
            """(?<total>[0-9,]+(?:\.[0-9]{1,2})?)"""
        private val statementOptions: Set<RegexOption> =
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        // First match wins. Prefer "total … due" / bill / payable — never bare "amount due" alone (collides with MAD).
        private val statementPatterns: List<Regex> = listOf(
            // Bill-app "smart statement for your <Bank> XXXX-NNNN … Bill amount: ₹N … Due date: Month d, yyyy".
            // Card digits are optional; a digitless bill resolves to the issuer's single card on capture.
            Regex(
                """smart\s+statement(?:(?:(?!bill\s+amount).)*?[xX*•]{2,}[-\s]?(?<digits>[0-9]{3,6}))?.*?bill\s+amount\s*(?:is|:)?\s*(?:₹|rs\.?|inr)\s*$totalAmountToken.{0,160}?due\s+date\s*(?:is|:)?\s*$dueDateToken""",
                statementOptions
            ),
            // UPI-app "Credit Card bill from <Issuer> Credit Card of ₹N is now generated. Due in K days yyyy-MM-dd".
            Regex(
                """credit\s+card\s+bill\s+from\s+.{1,60}?\s+of\s+(?:₹|rs\.?|inr)\s*$totalAmountToken\s+is\s+now\s+generated.{0,80}?due\s+in\s+\d{1,2}\s+days?\s*(?:on|:|-)?\s*$dueDateToken""",
                statementOptions
            ),
            Regex(
                """statement.*?card.*?([xX*•]*?(?<digits>[0-9]{3,6})).*?(?:for|of)\s*(?:₹|rs\.?|inr)\s*$totalAmountToken.*?(?:due\s+date|payment\s+due(?:\s+date)?)\s*(?:is\s*)?$dueDateToken""",
                statementOptions
            ),
            Regex(
                """(?:card|sbi\s+card).*?([xX*•]*?(?<digits>[0-9]{3,6})).*?total(?:\s+amount)?\s+due.{0,120}?(?:₹|rs\.?|inr)\s*$totalAmountToken.{0,160}?(?:payment\s+due\s+date|due\s+date|pay\s+by)\s*(?:is|:)?\s*$dueDateToken""",
                statementOptions
            ),
            Regex(
                """total(?:\s+amount)?\s+due.{0,120}?(?:₹|rs\.?|inr)\s*$totalAmountToken.{0,160}?(?:payment\s+due\s+date|due\s+date|pay\s+by)\s*(?:is|:)?\s*$dueDateToken""",
                statementOptions
            ),
            // "bill of INR X" / "amount payable Rs.X" (ICICI/Kotak-style generation alerts)
            Regex(
                """(?:credit\s+)?card.*?([xX*•]*?(?<digits>[0-9]{3,6})).*?(?:bill\s+of|amount\s+payable|outstanding(?:\s+(?:amount|balance))?)\s*(?:is|:)?\s*(?:₹|rs\.?|inr)\s*$totalAmountToken.{0,160}?(?:payment\s+due\s+date|due\s+date|pay\s+by)\s*(?:is|:)?\s*$dueDateToken""",
                statementOptions
            )
        )
        private val minimumDuePattern: Regex = Regex(
            """(?:min(?:imum)?(?:\s+amt|\s+amount)?\s+due|mad)\s*(?:is|:)?\s*(?:₹|rs\.?|inr)?[.\s]*(?<min>[0-9,]+(?:\.[0-9]{1,2})?)""",
            RegexOption.IGNORE_CASE
        )
        private val strongTransactionVerbs: List<String> = listOf(
            "debited",
            "credited",
            "deducted",
            "spent",
            "paid",
            "withdrawn",
            "transferred",
            "received",
            "deposited",
            "has been used",
            "refunded",
            "reversed",
            "refund",
            "reversal",
            "repayment",
            "cashback",
            "bill payment",
            "payment of",
            "payment received",
            "credited by",
            "credited with"
        )
        private val completedPaymentVerbs: List<String> = listOf(
            "debited",
            "credited",
            "deducted",
            "spent",
            "paid",
            "withdrawn",
            "transferred",
            "received",
            "deposited",
            "refunded",
            "reversed"
        )
        // Letter-bounded (text is lowercased) so "Prepaid" in order mails or "unpaid" is not a money verb;
        // a digit may touch the verb ("Rs.500debited").
        private fun wordPattern(words: List<String>): Regex = Regex(
            words.joinToString(separator = "|", prefix = """(?<![a-z])(?:""", postfix = """)(?![a-z])""") { word ->
                Regex.escape(word).replace(" ", """\E\s+\Q""")
            }
        )
        private val strongTransactionVerbPattern: Regex by lazy { wordPattern(strongTransactionVerbs) }
        private val completedPaymentVerbPattern: Regex by lazy { wordPattern(completedPaymentVerbs) }
        private val ZERO_WIDTH: Regex = Regex("[\u200B-\u200D\uFEFF]")
        private val channelRules: List<ChannelRule> = listOf(
            ChannelRule("upi", TransactionChannel.UPI),
            ChannelRule("imps", TransactionChannel.IMPS),
            ChannelRule("neft", TransactionChannel.NEFT),
            ChannelRule("rtgs", TransactionChannel.RTGS),
            ChannelRule("atm", TransactionChannel.ATM),
            ChannelRule("pos", TransactionChannel.POS),
            ChannelRule("card", TransactionChannel.CARD),
            ChannelRule("wallet", TransactionChannel.WALLET),
            ChannelRule("online", TransactionChannel.ONLINE)
        )
        private val explicitUpiSignal: Regex = Regex("""\bupi\b""", RegexOption.IGNORE_CASE)
        // HDFC card SMS: "On 2026-12-08:23:12:59" (also "T" or a space before the time).
        private val OCCURRED_ON_ISO: Regex = Regex(
            """\bon\s+(\d{4}-\d{2}-\d{2})[:T\s](\d{2}):(\d{2})(?::(\d{2}))?""",
            RegexOption.IGNORE_CASE
        )
        // E-mail tables: "Date: 01/12/2026" (no "on").
        private val OCCURRED_DATE_LABEL: Regex = Regex(
            """\bdate\s*:\s*(\d{1,2}[-/]\d{1,2}[-/]\d{2,4}|\d{1,2}[-/ ][A-Za-z]{3}[-/ ,]*\d{2,4})(?:\s+(?:at\s+)?(\d{1,2}):(\d{2})(?::(\d{2}))?)?""",
            RegexOption.IGNORE_CASE
        )
        // Footer text that a lazy merchant capture can run into on e-mails and card SMS.
        private val MERCHANT_TRAILING_BOILERPLATE: Regex = Regex(
            """\s+(?:via\b|using\b|please\b|if\s+you\b|not\s+you\b|for\s+(?:any|related|more)\b|report\b|powered\s+by\b|to\s+block\b|call\s+\d|sms\s+block\b|sender\s+bank\b|ifsc\b|(?:is\s+|was\s+)?successful(?:ly)?\b).*$""",
            RegexOption.IGNORE_CASE
        )
        private const val MAX_MERCHANT_LENGTH: Int = 60
        private const val OCCURRED_DATE_TOKEN: String =
            """(?:\d{1,2}[-/ ][A-Za-z]{3}(?:,?\s*\d{2,4})?|\d{1,2}[-/]\d{1,2}[-/]\d{2,4}|[A-Za-z]{3}\s+\d{1,2},?\s+\d{4})"""
        private const val OCCURRED_TIME: String =
            """(?<hour>\d{1,2}):(?<minute>\d{2})(?::(?<second>\d{2}))?(?:\s*(?<meridiem>[ap]\.?m\.?))?"""
        // iMobile: "at 10:15 a.m. on 12-12-2026" (time comes before date).
        private val OCCURRED_TIME_BEFORE_DATE: Regex = Regex(
            """\bat\s+$OCCURRED_TIME\s+on\s+(?<date>$OCCURRED_DATE_TOKEN)""",
            RegexOption.IGNORE_CASE
        )
        private val OCCURRED_ON_DATE: Regex = Regex(
            """\bon\s+(?<date>$OCCURRED_DATE_TOKEN)(?:\s+at\s+$OCCURRED_TIME)?""",
            RegexOption.IGNORE_CASE
        )
        private val occurredDateFormatters: List<java.time.format.DateTimeFormatter> = listOf(
            "d MMM yyyy", "dd MMM yyyy", "d MMM, yyyy", "dd MMM, yyyy",
            "d MMM yy", "dd MMM yy", "d-MMM-yyyy", "d-MMM-yy",
            "dd-MMM-yyyy", "dd-MMM-yy", "d/MM/yyyy", "d/MM/yy",
            "dd/MM/yyyy", "dd/MM/yy", "d-MM-yyyy", "d-MM-yy",
            "MMM d, yyyy", "MMM d yyyy"
        ).map { pattern ->
            java.time.format.DateTimeFormatterBuilder()
                .parseCaseInsensitive()
                .appendPattern(pattern)
                .toFormatter(Locale.ENGLISH)
        }
        private val occurredYearlessPatterns: List<String> = listOf(
            "d-MMM",
            "dd-MMM",
            "d MMM",
            "dd MMM"
        )
    }
}
