package com.ftracker.mobile.feature.accounts.presentation

import java.math.BigDecimal
import java.math.RoundingMode

object AccountsFormValidator {
    private val minorUnitMultiplier: BigDecimal = BigDecimal("100")

    fun isValidLastDigits(value: String): Boolean {
        return value.trim().matches(Regex("^[0-9]{3,6}$"))
    }

    fun parseAmountMinor(value: String): Long? {
        val trimmed: String = value.trim()
        if (trimmed.isBlank()) {
            return null
        }
        val parsed: BigDecimal = trimmed.toBigDecimalOrNull() ?: return null
        if (parsed < BigDecimal.ZERO || parsed.scale() > 2) {
            return null
        }
        return try {
            parsed.multiply(minorUnitMultiplier).setScale(0, RoundingMode.UNNECESSARY).longValueExact()
        } catch (_: ArithmeticException) {
            null
        }
    }

    fun parseRewardRateBps(value: String): Int? {
        val trimmed: String = value.trim()
        if (trimmed.isBlank()) {
            return null
        }
        val parsed: BigDecimal = trimmed.toBigDecimalOrNull() ?: return null
        if (parsed < BigDecimal.ZERO || parsed.scale() > 2) {
            return null
        }
        return try {
            parsed.multiply(BigDecimal("100")).setScale(0, RoundingMode.UNNECESSARY).intValueExact()
        } catch (_: ArithmeticException) {
            null
        }
    }

    fun parseStatementDay(value: String): Int? {
        val trimmed: String = value.trim()
        if (trimmed.isBlank()) {
            return null
        }
        return trimmed.toIntOrNull()?.takeIf { day -> day in 1..31 }
    }

    fun parseUsageMark(value: String, blankMeansOff: Boolean): Int? {
        val trimmed: String = value.trim()
        if (trimmed.isBlank()) {
            return if (blankMeansOff) 0 else null
        }
        return trimmed.toIntOrNull()?.takeIf { percent -> percent in 1..100 }
    }
}
