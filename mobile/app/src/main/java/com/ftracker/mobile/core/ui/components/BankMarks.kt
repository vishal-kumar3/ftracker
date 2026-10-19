package com.ftracker.mobile.core.ui.components

import androidx.annotation.ColorRes
import com.ftracker.mobile.R
import java.util.Locale

data class BankMark(
    val monogram: String,
    @ColorRes val fgRes: Int,
    @ColorRes val bgRes: Int
)

object BankMarks {
    fun forCode(bankCode: String?): BankMark {
        val code: String = bankCode?.trim()?.uppercase(Locale.US).orEmpty()
        return when (code) {
            "HDFC" -> BankMark("HD", R.color.c_cat_transport, R.color.c_cat_transport_bg)
            "ICICI" -> BankMark("IC", R.color.c_cat_health, R.color.c_cat_health_bg)
            "AXIS" -> BankMark("AX", R.color.c_cat_shopping, R.color.c_cat_shopping_bg)
            "SBI" -> BankMark("SB", R.color.c_cat_bills, R.color.c_cat_bills_bg)
            "KOTAK" -> BankMark("KO", R.color.c_status_overdue, R.color.c_status_overdue_subtle)
            "SLICE" -> BankMark("SL", R.color.c_cat_entertainment, R.color.c_cat_entertainment_bg)
            "CASH" -> BankMark("₹", R.color.c_cat_groceries, R.color.c_cat_groceries_bg)
            "" -> unknown()
            else -> if (code.length >= 2) {
                BankMark(code.take(2), R.color.c_cat_other, R.color.c_cat_other_bg)
            } else {
                unknown()
            }
        }
    }

    private fun unknown(): BankMark {
        return BankMark("?", R.color.c_text_tertiary, R.color.c_surface_sunken)
    }
}
