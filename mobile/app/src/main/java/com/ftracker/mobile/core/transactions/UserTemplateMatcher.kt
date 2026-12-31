package com.ftracker.mobile.core.transactions

import java.text.Normalizer
import java.util.Locale

enum class TemplateSlot {
    AMOUNT,
    DIRECTION,
    ACCOUNT,
    PAYEE,
    REF
}

data class UserAlertTemplate(
    val sender: String,
    val template: String
)

data class TeachSpan(
    val start: Int,
    val end: Int,
    val slot: TemplateSlot
)

object UserTemplateMatcher {
    const val CONFIDENCE: Double = 0.60
    const val PATTERN_ID: String = "user-template"
    private val slotToken: Regex = Regex("""\{(AMOUNT|DIRECTION|ACCOUNT|PAYEE|REF|DATE|TIME|ID)\}""")
    private val datePattern: Regex = Regex(
        """\b(?:\d{4}-\d{2}-\d{2}|\d{1,2}[-/]\d{1,2}[-/]\d{2,4}|\d{1,2}[-/\s](?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*[-/\s,]+\d{2,4})\b""",
        RegexOption.IGNORE_CASE
    )
    private val timePattern: Regex = Regex(
        """\b\d{1,2}:\d{2}(?::\d{2})?(?:\s*[AaPp]\.?[Mm]\.?)?\b"""
    )
    private val vpaPattern: Regex = Regex("""\b[A-Za-z0-9._+-]+@[A-Za-z0-9.-]+\b""")
    private val phonePattern: Regex = Regex("""\b\d{10}\b""")
    private val maskPattern: Regex = Regex(
        """(?i)(?:[x*]{2,8}|[•·]{2,8})-?\d{3,6}"""
    )
    private val refPattern: Regex = Regex("""\b(?=[A-Za-z0-9]*\d)[A-Za-z0-9]{6,}\b""")
    private val amountPattern: Regex = Regex(
        """(?i)(?:₹|rs\.?|inr)\s*[0-9,]+(?:\.[0-9]{1,2})?|\b[0-9,]+\.[0-9]{1,2}\b"""
    )
    private val debitWords: Set<String> = setOf(
        "sent", "debited", "spent", "paid", "withdrawn", "deducted", "transferred", "purchase", "debit"
    )
    private val creditWords: Set<String> = setOf(
        "credited", "received", "deposited", "refunded", "credit"
    )
    private val wordPattern: Regex = Regex("""\S+""")
    // UPI-style strings (2+ slashes) split on "/"; "-" and ":" only between real words, so A/c, dates and DLT senders stay whole.
    private val slashSeparator: Regex = Regex("""(?<!\d)/|/(?!\d)""")
    private val wordSeparator: Regex = Regex("""(?<=[A-Za-z0-9]{4})-(?=[A-Za-z]{4})|(?<=[A-Za-z]{3}):(?=[A-Za-z0-9])""")
    private val currencyPrefix: Regex = Regex("""(?i)^(?:₹|rs\.?|inr)\s*""")
    private val trailingPunctuation: Regex = Regex("""[.,;:]+$""")

    fun normalizeSender(sender: String): String {
        return SenderRegistry.normalizeHeader(sender) ?: sender.trim().lowercase(Locale.US)
    }

    fun tokenize(text: String): List<TeachToken> {
        val tokens: MutableList<TeachToken> = mutableListOf()
        wordPattern.findAll(text).forEach { word ->
            val value: String = word.value
            val slashes: List<IntRange> = if (value.count { char -> char == '/' } >= 2) {
                slashSeparator.findAll(value).map { match -> match.range }.toList()
            } else {
                emptyList()
            }
            val cuts: List<Int> = (slashes + wordSeparator.findAll(value).map { match -> match.range })
                .map { range -> range.first }
                .sorted()
            var from: Int = 0
            (cuts + value.length).forEach { cut ->
                if (cut > from) {
                    val start: Int = word.range.first + from
                    val end: Int = word.range.first + cut
                    tokens.add(TeachToken(start = start, end = end, text = value.substring(from, cut)))
                }
                from = cut + 1
            }
        }
        return tokens
    }

    fun buildTemplate(normalizedText: String, spans: List<TeachSpan>): String? {
        if (spans.none { span -> span.slot == TemplateSlot.AMOUNT }) {
            return null
        }
        if (spans.none { span -> span.slot == TemplateSlot.DIRECTION }) {
            return null
        }
        val ordered: List<TeachSpan> = spans.sortedBy { span -> span.start }
        if (ordered.any { span -> span.start < 0 || span.end > normalizedText.length || span.start >= span.end }) {
            return null
        }
        for (index in 1 until ordered.size) {
            if (ordered[index].start < ordered[index - 1].end) {
                return null
            }
        }
        val builder: StringBuilder = StringBuilder(normalizedText)
        for (span in ordered.asReversed()) {
            builder.replace(span.start, span.end, "{${span.slot.name}}")
        }
        return canonicalizeSenderPrefix(autoSlotLeftovers(builder.toString()))
    }

    fun syntheticSample(template: String, sender: String): String? {
        val slotted: String = canonicalizeSenderPrefix(autoSlotLeftovers(template))
        if (hasIdentifierLiteral(slotted)) {
            return null
        }
        val filled: String = slotted
            .replace("{AMOUNT}", "123.45")
            .replace("{DIRECTION}", "debited")
            .replace("{ACCOUNT}", "XX1234")
            .replace("{PAYEE}", "SAMPLE SHOP")
            .replace("{REF}", "600000000123")
            .replace("{DATE}", "01-01-26")
            .replace("{TIME}", "09:00")
            .replace("{ID}", "XXXXXX")
        val prefix: String = sender.trim().ifBlank { "Test Bank" }
        return if (filled.startsWith(prefix, ignoreCase = true)) filled else "$prefix $filled"
    }

    fun match(
        input: TransactionAlertInput,
        normalizedText: String,
        templates: List<UserAlertTemplate>
    ): ParsedTransaction? {
        val sender: String = normalizeSender(input.title)
        val candidates: List<UserAlertTemplate> = templates.filter { template ->
            normalizeSender(template.sender) == sender
        }
        val canonicalText: String = canonicalizeSenderPrefix(normalizedText)
        for (template in candidates) {
            val parsed: ParsedTransaction? = matchOne(
                input = input,
                matchText = canonicalText,
                rawText = normalizedText,
                template = canonicalizeSenderPrefix(template.template)
            )
            if (parsed != null) {
                return parsed
            }
        }
        return null
    }

    fun parseTaught(
        input: TransactionAlertInput,
        normalizedText: String,
        spans: List<TeachSpan>
    ): ParsedTransaction? {
        val amountText: String = spanText(normalizedText, spans, TemplateSlot.AMOUNT) ?: return null
        val directionText: String = spanText(normalizedText, spans, TemplateSlot.DIRECTION) ?: return null
        return buildParsed(
            input = input,
            normalizedText = normalizedText,
            amountText = amountText,
            directionText = directionText,
            accountText = spanText(normalizedText, spans, TemplateSlot.ACCOUNT),
            payeeText = spanText(normalizedText, spans, TemplateSlot.PAYEE),
            referenceText = spanText(normalizedText, spans, TemplateSlot.REF)
        )
    }

    private fun matchOne(
        input: TransactionAlertInput,
        matchText: String,
        rawText: String,
        template: String
    ): ParsedTransaction? {
        val regex: Regex = compile(template) ?: return null
        val match: MatchResult = regex.find(matchText) ?: return null
        return buildParsed(
            input = input,
            normalizedText = rawText,
            amountText = match.groupOrNull("amount") ?: return null,
            directionText = match.groupOrNull("direction") ?: return null,
            accountText = match.groupOrNull("account"),
            payeeText = match.groupOrNull("payee"),
            referenceText = match.groupOrNull("ref")
        )
    }

    private fun buildParsed(
        input: TransactionAlertInput,
        normalizedText: String,
        amountText: String,
        directionText: String,
        accountText: String?,
        payeeText: String?,
        referenceText: String?
    ): ParsedTransaction? {
        if (RegexTransactionParser.hasOnlyForeignAmount(normalizedText)) {
            return null
        }
        val amountMinor: Long = parseAmount(amountText) ?: return null
        if (amountMinor <= 0L) {
            return null
        }
        val type: TransactionType = directionOf(directionText) ?: return null
        val lastDigits: String? = accountText?.filter { char -> char.isDigit() }?.takeLast(4)
            ?.takeIf { digits -> digits.length >= 3 }
        val merchantName: String? = payeeText?.trim()?.trim('.', ',', ';')
            ?.takeIf { value -> value.length in 2..80 }
        val reference: String? = referenceText?.trim()?.trim('.', ',', ';')
            ?.takeIf { value -> value.length >= 6 }
        val bank: String? = SenderRegistry.resolve(input.title, input.sourcePackage)?.bankCode
        val channel: TransactionChannel = if (merchantName?.contains("@") == true) {
            TransactionChannel.UPI
        } else {
            TransactionChannel.UNKNOWN
        }
        val instrumentType: PaymentInstrumentType = when {
            normalizedText.contains("credit card", ignoreCase = true) -> PaymentInstrumentType.CREDIT_CARD
            normalizedText.contains("a/c", ignoreCase = true) ||
                normalizedText.contains("acct", ignoreCase = true) ||
                normalizedText.contains("account", ignoreCase = true) -> PaymentInstrumentType.ACCOUNT
            lastDigits != null -> PaymentInstrumentType.ACCOUNT
            else -> PaymentInstrumentType.UNKNOWN
        }
        return ParsedTransaction(
            sourceId = input.sourceId,
            sourceBankCode = bank,
            type = type,
            amountMinor = amountMinor,
            currencyCode = "INR",
            channel = channel,
            instrument = PaymentInstrument(type = instrumentType, lastDigits = lastDigits),
            merchantName = merchantName,
            reference = reference,
            availableBalanceMinor = null,
            confidence = CONFIDENCE,
            confidenceReasons = setOf(ParseConfidenceReason.GENERIC_PATTERN),
            confidenceBand = parseConfidenceBand(CONFIDENCE),
            rawText = normalizedText,
            occurredAtEpochMs = input.postedAtEpochMs,
            isTimeUnknown = false,
            merchantRaw = merchantName
        )
    }

    internal fun parseAmount(value: String): Long? {
        val stripped: String = trailingPunctuation.replace(
            currencyPrefix.replace(value.trim(), "").replace(",", ""),
            ""
        )
        return RegexTransactionParser.parseAmountMinorValue(stripped)
    }

    fun directionOf(value: String): TransactionType? {
        val token: String = value.trim().lowercase(Locale.US).trim('.', ',', ';')
        return when {
            token in debitWords || debitWords.any { word -> token.contains(word) } -> TransactionType.DEBIT
            token in creditWords || creditWords.any { word -> token.contains(word) } -> TransactionType.CREDIT
            else -> null
        }
    }

    fun directionLabel(value: String): String {
        return when (directionOf(value)) {
            TransactionType.DEBIT -> "Money out"
            TransactionType.CREDIT -> "Money in"
            else -> value
        }
    }

    private fun canonicalizeSenderPrefix(text: String): String {
        val first: String = text.substringBefore(' ')
        val normalized: String = SenderRegistry.normalizeHeader(first) ?: return text
        return if (text.length == first.length) normalized else normalized + text.substring(first.length)
    }

    private fun compile(template: String): Regex? {
        if (!template.contains("{AMOUNT}") || !template.contains("{DIRECTION}")) {
            return null
        }
        val builder: StringBuilder = StringBuilder()
        var cursor: Int = 0
        val matches: List<MatchResult> = slotToken.findAll(template).toList()
        matches.forEachIndexed { index, match ->
            builder.append(literalPattern(template.substring(cursor, match.range.first)))
            val isLast: Boolean = index == matches.lastIndex && match.range.last == template.lastIndex
            builder.append(slotPattern(match.groupValues[1], isLastSlot = isLast))
            cursor = match.range.last + 1
        }
        builder.append(literalPattern(template.substring(cursor)))
        return runCatching { Regex(builder.toString(), RegexOption.IGNORE_CASE) }.getOrNull()
    }

    private fun slotPattern(name: String, isLastSlot: Boolean): String {
        return when (name) {
            "AMOUNT" -> """(?<amount>(?:₹|rs\.?|inr)?\s*[0-9,]+(?:\.[0-9]{1,2})?[.,;:]?)"""
            "DIRECTION" -> if (isLastSlot) """(?<direction>\S+(?:\s+\S+)*)""" else """(?<direction>\S+(?:\s+\S+)*?)"""
            "ACCOUNT" -> if (isLastSlot) """(?<account>\S+(?:\s+\S+)*)""" else """(?<account>\S+(?:\s+\S+)*?)"""
            "PAYEE" -> if (isLastSlot) """(?<payee>.+)""" else """(?<payee>.+?)"""
            "REF" -> """(?<ref>[A-Za-z0-9]{6,})"""
            "DATE" -> """(?:\d{4}-\d{2}-\d{2}|\d{1,2}[-/]\d{1,2}[-/]\d{2,4}|\d{1,2}[-/\s](?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*[-/\s,]+\d{2,4})"""
            "TIME" -> """(?:\d{1,2}:\d{2}(?::\d{2})?(?:\s*[AaPp]\.?[Mm]\.?)?)"""
            "ID" -> """\S+"""
            else -> Regex.escape("{$name}")
        }
    }

    private fun literalPattern(literal: String): String {
        if (literal.isEmpty()) {
            return ""
        }
        val collapsed: String = Normalizer.normalize(literal, Normalizer.Form.NFKC)
        if (collapsed.isBlank()) {
            return """\s+"""
        }
        val pattern: String = collapsed.split(Regex("""\s+""")).filter { part -> part.isNotEmpty() }
            .joinToString(separator = """\s+""") { part -> Regex.escape(part) }
        val prefix: String = if (collapsed.first().isWhitespace()) """\s+""" else ""
        val suffix: String = if (collapsed.last().isWhitespace()) """\s+""" else ""
        return prefix + pattern + suffix
    }

    private fun autoSlotLeftovers(template: String): String {
        var result: String = autoSlotDatesAndTimes(template)
        result = replaceLeftovers(result, vpaPattern, preferred = "{PAYEE}")
        result = replaceLeftovers(result, maskPattern, preferred = "{ACCOUNT}")
        result = replaceLeftovers(result, phonePattern, preferred = "{PAYEE}")
        result = replaceLeftovers(result, amountPattern, preferred = "{AMOUNT}")
        result = replaceLeftovers(result, refPattern, preferred = "{REF}")
        return result.replace(Regex("""\s+"""), " ").trim()
    }

    private fun autoSlotDatesAndTimes(template: String): String {
        val withoutSlots: String = slotToken.replace(template, " ")
        var result: String = template
        datePattern.findAll(withoutSlots).map { match -> match.value }.distinct().forEach { date ->
            result = result.replace(date, "{DATE}")
        }
        timePattern.findAll(slotToken.replace(result, " ")).map { match -> match.value }.distinct()
            .forEach { time ->
                result = result.replace(time, "{TIME}")
            }
        return result
    }

    private fun replaceLeftovers(template: String, pattern: Regex, preferred: String): String {
        val withoutSlots: String = slotToken.replace(template, " ")
        var result: String = template
        pattern.findAll(withoutSlots).map { match -> match.value }.distinct()
            .sortedByDescending { value -> value.length }
            .forEach { value ->
                val slot: String = if (result.contains(preferred)) "{ID}" else preferred
                result = result.replace(value, slot)
            }
        return result
    }

    private fun hasIdentifierLiteral(template: String): Boolean {
        val withoutSlots: String = slotToken.replace(template, " ")
        return vpaPattern.containsMatchIn(withoutSlots) ||
            phonePattern.containsMatchIn(withoutSlots) ||
            maskPattern.containsMatchIn(withoutSlots) ||
            refPattern.containsMatchIn(withoutSlots) ||
            amountPattern.containsMatchIn(withoutSlots)
    }

    private fun spanText(text: String, spans: List<TeachSpan>, slot: TemplateSlot): String? {
        val span: TeachSpan = spans.firstOrNull { item -> item.slot == slot } ?: return null
        return text.substring(span.start, span.end)
    }

    private fun MatchResult.groupOrNull(name: String): String? {
        return try {
            groups[name]?.value?.takeIf { value -> value.isNotBlank() }
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

data class TeachToken(
    val start: Int,
    val end: Int,
    val text: String
)
