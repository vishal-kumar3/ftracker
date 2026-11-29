package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.insights.domain.SpendPeriod

/** Card cycle closing day: user-set wins, else learned from the latest statement date, else unknown. */
object AccountStatementDay {
    /** "Leave the stored day alone": an absent Sync field, or a save path that does not edit it. */
    const val UNCHANGED: Int = 0
    val VALID: IntRange = 1..31
    private const val CREDIT_CARD: String = "CREDIT_CARD"

    fun isValidRequest(day: Int?): Boolean = day == null || day == UNCHANGED || day in VALID

    /** Stored value after an edit. Non-credit-card kinds never keep a statement day. */
    fun applyEdit(requested: Int?, existing: Int?, kind: String): Int? {
        require(isValidRequest(requested)) { "statementDay must be 1-31 or null" }
        if (kind != CREDIT_CARD) {
            return null
        }
        return if (requested == UNCHANGED) existing else requested
    }

    fun resolve(account: AccountEntity, statements: List<CardStatementEntity>): Int? {
        if (account.kind != CREDIT_CARD) {
            return null
        }
        account.statementDay?.takeIf { day -> day in VALID }?.let { day -> return day }
        // ponytail: a statement dated on a clamped short-month day (30 Apr for a 31st card) learns 30;
        // the user can set the day to fix it. Upgrade: learn from the most common day across statements.
        return statements
            .filter { row ->
                row.accountId == account.id && row.deletedAtEpochMs == null && row.statementDateEpochMs != null
            }
            .maxByOrNull { row -> row.statementDateEpochMs!! }
            ?.let { row -> SpendPeriod.istDate(row.statementDateEpochMs!!).dayOfMonth }
    }
}
