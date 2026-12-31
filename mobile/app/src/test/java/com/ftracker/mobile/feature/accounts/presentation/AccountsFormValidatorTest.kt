package com.ftracker.mobile.feature.accounts.presentation

import com.ftracker.mobile.feature.accounts.domain.CardLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountsFormValidatorTest {
    @Test
    fun lastDigitsRequiresThreeToSixDigits(): Unit {
        assertFalse(AccountsFormValidator.isValidLastDigits("12"))
        assertTrue(AccountsFormValidator.isValidLastDigits("123"))
        assertTrue(AccountsFormValidator.isValidLastDigits("123456"))
        assertFalse(AccountsFormValidator.isValidLastDigits("1234567"))
        assertFalse(AccountsFormValidator.isValidLastDigits("12a4"))
    }

    @Test
    fun amountAndRewardRateRejectInvalidPrecisionAndOverflow(): Unit {
        assertEquals(12550L, AccountsFormValidator.parseAmountMinor("125.50"))
        assertNull(AccountsFormValidator.parseAmountMinor("-1"))
        assertNull(AccountsFormValidator.parseAmountMinor("1.001"))
        assertEquals(135, AccountsFormValidator.parseRewardRateBps("1.35"))
        assertNull(AccountsFormValidator.parseRewardRateBps("-0.5"))
        assertNull(AccountsFormValidator.parseRewardRateBps("1.001"))
    }

    @Test
    fun optionalDaysAndUsageMarksValidateBoundaries(): Unit {
        assertNull(AccountsFormValidator.parseStatementDay(""))
        assertEquals(31, AccountsFormValidator.parseStatementDay("31"))
        assertNull(AccountsFormValidator.parseStatementDay("32"))
        assertEquals(0, AccountsFormValidator.parseUsageMark("", blankMeansOff = true))
        assertNull(AccountsFormValidator.parseUsageMark("", blankMeansOff = false))
        assertEquals(100, AccountsFormValidator.parseUsageMark("100", blankMeansOff = true))
        assertNull(AccountsFormValidator.parseUsageMark("101", blankMeansOff = true))
    }

    @Test
    fun newCardTakesTheLookNoExistingCardUses(): Unit {
        assertEquals(CardLook.INK, AccountsFormValidator.preferredCardLook(emptyList()))
        assertEquals(
            CardLook.PLUM,
            AccountsFormValidator.preferredCardLook(listOf(CardLook.INK, CardLook.TEAL))
        )
        assertEquals(
            CardLook.INK,
            AccountsFormValidator.preferredCardLook(CardLook.entries)
        )
    }
}
