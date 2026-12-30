package com.ftracker.mobile.core.ui.components

object NumpadInput {
    fun append(input: String, key: Char): String {
        if (key == BACKSPACE) {
            return backspace(input)
        }
        if (key != DECIMAL_POINT && key !in '0'..'9') {
            return input
        }
        if (key == DECIMAL_POINT && (input.contains(DECIMAL_POINT) || input.length >= MAX_INPUT_LENGTH)) {
            return input
        }
        if (key in '0'..'9' && input.substringAfter(DECIMAL_POINT, "").length >= MAX_DECIMAL_DIGITS) {
            return input
        }
        val candidate: String = normalize(input + key)
        return if (amountMinor(candidate) == null) input else candidate
    }

    fun backspace(input: String): String {
        return input.dropLast(1)
    }

    fun amountMinor(input: String): Long? {
        if (input.isEmpty()) {
            return 0L
        }
        if (input.count { character: Char -> character == DECIMAL_POINT } > 1) {
            return null
        }
        val parts: List<String> = input.split(DECIMAL_POINT)
        val wholeText: String = parts[0].ifEmpty { "0" }
        val fractionalText: String = parts.getOrElse(1) { "" }
        if (!wholeText.all { character: Char -> character in '0'..'9' } ||
            !fractionalText.all { character: Char -> character in '0'..'9' } ||
            fractionalText.length > MAX_DECIMAL_DIGITS
        ) {
            return null
        }
        val whole: Long = wholeText.toLongOrNull() ?: return null
        if (whole > Long.MAX_VALUE / MINOR_PER_RUPEE) {
            return null
        }
        val paise: Long = when (fractionalText.length) {
            0 -> 0L
            1 -> (fractionalText[0] - '0') * 10L
            else -> fractionalText.toLongOrNull() ?: return null
        }
        val wholeMinor: Long = whole * MINOR_PER_RUPEE
        if (wholeMinor > Long.MAX_VALUE - paise) {
            return null
        }
        return wholeMinor + paise
    }

    fun fromAmountMinor(amountMinor: Long): String {
        if (amountMinor <= 0L) {
            return ""
        }
        val rupees: Long = amountMinor / MINOR_PER_RUPEE
        val paise: Long = amountMinor % MINOR_PER_RUPEE
        if (paise == 0L) {
            return rupees.toString()
        }
        val fraction: String = paise.toString().padStart(MAX_DECIMAL_DIGITS, '0').trimEnd('0')
        return "$rupees$DECIMAL_POINT$fraction"
    }

    private fun normalize(input: String): String {
        if (input.isEmpty() || input.startsWith("0$DECIMAL_POINT")) {
            return input
        }
        val integer: String = input.substringBefore(DECIMAL_POINT).trimStart('0')
        val fraction: String = input.substringAfter(DECIMAL_POINT, "")
        val normalizedInteger: String = integer.ifEmpty { "0" }
        return if (input.contains(DECIMAL_POINT)) {
            "$normalizedInteger$DECIMAL_POINT$fraction"
        } else {
            normalizedInteger
        }
    }

    private const val BACKSPACE: Char = '\b'
    private const val DECIMAL_POINT: Char = '.'
    private const val MAX_DECIMAL_DIGITS: Int = 2
    private const val MAX_INPUT_LENGTH: Int = 20
    private const val MINOR_PER_RUPEE: Long = 100L
}
