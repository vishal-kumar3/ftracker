package com.ftracker.mobile.feature.transactions.presentation

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class AddEditFormatsTest {
    @Test
    fun rupeesDropsPaiseOnlyWhenWhole(): Unit {
        val india: Locale = Locale.forLanguageTag("en-IN")
        assertEquals("₹486", AddEditFormats.rupees(48_600L, india))
        assertEquals("₹486.50", AddEditFormats.rupees(48_650L, india))
    }

    @Test
    fun selectedCategoryIsNeverHiddenBehindMore(): Unit {
        val ids: List<String> = listOf("a", "b", "c", "d", "e")
        assertEquals(listOf("a", "b", "c"), AddEditFormats.visibleCategoryIds(ids, null))
        assertEquals(listOf("a", "b", "c"), AddEditFormats.visibleCategoryIds(ids, "b"))
        assertEquals(listOf("a", "b", "e"), AddEditFormats.visibleCategoryIds(ids, "e"))
        assertEquals(listOf("a", "b", "c"), AddEditFormats.visibleCategoryIds(ids, "gone"))
    }

    @Test
    fun typedAmountUsesIndianGrouping(): Unit {
        assertEquals("999", AddEditFormats.groupAmount("999"))
        assertEquals("1,000", AddEditFormats.groupAmount("1000"))
        assertEquals("1,23,45,678.50", AddEditFormats.groupAmount("12345678.50"))
        assertEquals("12,345.", AddEditFormats.groupAmount("1,2345."))
        assertEquals("", AddEditFormats.groupAmount(""))
        assertEquals(4, AddEditFormats.cursorAfter("1,23,456", 3))
    }

    @Test
    fun moneyReceivedDefaultsToABankUntilTheUserPicks(): Unit {
        val bank: AccountEntity = AccountEntity(
            id = "bank",
            displayName = "Sample Savings",
            kind = "BANK",
            bankCode = "AXIS",
            lastDigits = "1234",
            creditLimitMinor = null,
            currencyCode = "INR",
            rewardBaseBps = 0,
            rewardCategoryJson = "{}",
            colorHex = null,
            isApproved = true,
            isArchived = false,
            createdAtEpochMs = 0L,
            updatedAtEpochMs = 0L,
            deletedAtEpochMs = null
        )
        val spent: AddTransactionUiState = AddTransactionUiState(accounts = listOf(bank))
        assertNull(spent.selectedAccountId)
        val received: AddTransactionUiState = spent.copy(segment = AddTransactionSegment.RECEIVED)
        assertEquals("bank", received.selectedAccountId)
        assertNull(received.copy(isAccountPicked = true).selectedAccountId)
    }

    @Test
    fun monthEffectFollowsTheKind(): Unit {
        assertEquals(MonthEffect.COUNTED, AddEditFormats.monthEffect(EditTransactionKind.ONE_OFF))
        assertEquals(MonthEffect.LOWERS, AddEditFormats.monthEffect(EditTransactionKind.REFUND))
        assertEquals(MonthEffect.NOT_COUNTED, AddEditFormats.monthEffect(EditTransactionKind.CARD_BILL_PAYMENT))
    }

    @Test
    fun aMoveNeedsTwoPickedAccountsThatDiffer(): Unit {
        assertTrue(AddEditFormats.isValidTransferPair("bank", "card"))
        assertFalse(AddEditFormats.isValidTransferPair("bank", "bank"))
        assertFalse(AddEditFormats.isValidTransferPair(null, "card"))
        assertFalse(AddEditFormats.isValidTransferPair("bank", null))
    }
}
