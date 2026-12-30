package com.ftracker.mobile.feature.transactions.domain

import com.ftracker.mobile.core.transactions.CaptureKind
import com.ftracker.mobile.core.transactions.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FamiliarSpendAutoApproveTest {
    private fun input(
        priorByCounterparty: Int = 0,
        priorByMerchantRule: Int = 0,
        duplicateOfId: String? = null,
        confidence: Double = 0.85,
        categoryId: String? = "dining",
        autoFileEnabled: Boolean = true,
        transferCounterpartyAccountId: String? = null,
        accountKind: String? = null,
        creditLimitMinor: Long? = null,
        kind: CaptureKind = CaptureKind.OTHER,
        transactionType: TransactionType = TransactionType.DEBIT,
        counterpartyKind: String? = "MERCHANT"
    ): FamiliarSpendAutoApprove.Input {
        return FamiliarSpendAutoApprove.Input(
            autoFileEnabled = autoFileEnabled,
            kind = kind,
            transactionType = transactionType,
            confidence = confidence,
            duplicateOfId = duplicateOfId,
            transferCounterpartyAccountId = transferCounterpartyAccountId,
            counterpartyKind = counterpartyKind,
            categoryId = categoryId,
            priorByCounterparty = priorByCounterparty,
            priorByMerchantRule = priorByMerchantRule,
            accountKind = accountKind,
            creditLimitMinor = creditLimitMinor
        )
    }

    @Test
    fun autoFilesWhenCounterpartyHasPriorApproval(): Unit {
        assertEquals("dining", FamiliarSpendAutoApprove.categoryToAutoFile(input(priorByCounterparty = 1)))
    }

    @Test
    fun autoFilesWhenMerchantRuleHasPriorApproval(): Unit {
        assertEquals("dining", FamiliarSpendAutoApprove.categoryToAutoFile(input(priorByMerchantRule = 1)))
    }

    @Test
    fun staysInInboxWithoutPriorActivity(): Unit {
        assertNull(FamiliarSpendAutoApprove.categoryToAutoFile(input()))
    }

    @Test
    fun skipsWhenDisabledOrDuplicateOrLowConfidence(): Unit {
        assertNull(FamiliarSpendAutoApprove.categoryToAutoFile(input(autoFileEnabled = false, priorByCounterparty = 2)))
        assertNull(FamiliarSpendAutoApprove.categoryToAutoFile(input(duplicateOfId = "dup", priorByCounterparty = 2)))
        assertNull(
            FamiliarSpendAutoApprove.categoryToAutoFile(
                input(confidence = 0.69, priorByCounterparty = 2)
            )
        )
    }

    @Test
    fun skipsPayeeOptedOutOfAutoApprove(): Unit {
        assertNull(
            FamiliarSpendAutoApprove.categoryToAutoFile(
                input(priorByCounterparty = 2).copy(counterpartyAllowsAutoFile = false)
            )
        )
    }

    @Test
    fun skipsCreditCardWithoutLimit(): Unit {
        assertNull(
            FamiliarSpendAutoApprove.categoryToAutoFile(
                input(
                    priorByCounterparty = 2,
                    accountKind = "CREDIT_CARD",
                    creditLimitMinor = null
                )
            )
        )
    }

    @Test
    fun skipsTransferOwnAccountCreditAndMoneyIn(): Unit {
        assertNull(
            FamiliarSpendAutoApprove.categoryToAutoFile(
                input(priorByCounterparty = 2, transferCounterpartyAccountId = "acct-2")
            )
        )
        assertNull(
            FamiliarSpendAutoApprove.categoryToAutoFile(
                input(priorByCounterparty = 2, counterpartyKind = "OWN_ACCOUNT")
            )
        )
        assertNull(
            FamiliarSpendAutoApprove.categoryToAutoFile(
                input(priorByCounterparty = 2, transactionType = TransactionType.CREDIT)
            )
        )
        assertNull(
            FamiliarSpendAutoApprove.categoryToAutoFile(
                input(priorByCounterparty = 2, kind = CaptureKind.REFUND)
            )
        )
        assertNull(
            FamiliarSpendAutoApprove.categoryToAutoFile(
                input(priorByCounterparty = 2, categoryId = "refund")
            )
        )
    }
}
