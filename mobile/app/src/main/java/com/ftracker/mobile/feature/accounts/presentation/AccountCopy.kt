package com.ftracker.mobile.feature.accounts.presentation

import android.content.Context
import com.ftracker.mobile.R

object AccountCopy {
    /** Basis points as a locale percent with one decimal, e.g. 350 → "3.5%". */
    fun returnRate(bps: Int, locale: java.util.Locale): String {
        val format: java.text.NumberFormat = java.text.NumberFormat.getPercentInstance(locale)
        format.minimumFractionDigits = 1
        format.maximumFractionDigits = 1
        return format.format(bps / 10_000.0)
    }

    fun kindLabel(context: Context, kind: String): String {
        val resId: Int = when (kind) {
            "CREDIT_CARD" -> R.string.account_kind_credit_card
            "DEBIT_CARD" -> R.string.account_kind_debit_card
            "WALLET" -> R.string.account_kind_wallet
            "CARD" -> R.string.accounts_kind_card
            "UNKNOWN" -> R.string.accounts_kind_unknown
            else -> R.string.account_kind_bank
        }
        return context.getString(resId)
    }

    fun statementStatusLabel(context: Context, status: String): String {
        val resId: Int = when (status.uppercase()) {
            "PAID" -> R.string.statement_status_paid
            "PARTIAL" -> R.string.statement_status_partial
            "OVERDUE" -> R.string.statement_status_overdue
            else -> R.string.statement_status_open
        }
        return context.getString(resId)
    }

    fun kindAndDigits(context: Context, kind: String, lastDigits: String?): String {
        val kindLabel: String = kindLabel(context, kind)
        val digits: String? = lastDigits?.takeIf { value -> value.isNotBlank() }?.let { value ->
            context.getString(R.string.accounts_digits_masked, value)
        }
        return if (digits == null) {
            kindLabel
        } else {
            context.getString(R.string.accounts_meta_format, kindLabel, digits)
        }
    }
}
