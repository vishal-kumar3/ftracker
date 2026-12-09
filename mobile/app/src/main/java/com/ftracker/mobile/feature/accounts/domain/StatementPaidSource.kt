package com.ftracker.mobile.feature.accounts.domain

object StatementPaidSource {
    /**
     * True when a statement is paid exactly by linked repayments (the same test `reopenStatement` uses to tell a
     * detected payment from a hand mark-paid). Only then is "Undo paid" the wrong words: nobody marked it.
     */
    fun isPaidByRepayment(isPaid: Boolean, paidMinor: Long, linkedMinor: Long): Boolean =
        isPaid && linkedMinor > 0L && linkedMinor == paidMinor
}
