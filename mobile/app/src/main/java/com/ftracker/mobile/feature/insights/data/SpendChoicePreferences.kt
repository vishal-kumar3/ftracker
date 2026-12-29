package com.ftracker.mobile.feature.insights.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.ftracker.mobile.feature.insights.domain.ComparisonChoice
import com.ftracker.mobile.feature.insights.domain.PeriodChoice
import com.ftracker.mobile.feature.insights.domain.SpendChoice
import com.ftracker.mobile.feature.insights.domain.SpendScope

/** Home scope, period and comparison choice in `ftracker_prefs` (not Room, not Sync). */
class SpendChoicePreferences(context: Context) {
    private val preferences: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun get(): SpendChoice {
        return SpendChoice.fromStored(
            period = preferences.getString(KEY_PERIOD, null),
            periodStart = preferences.getString(KEY_PERIOD_START, null),
            periodEnd = preferences.getString(KEY_PERIOD_END, null),
            comparison = preferences.getString(KEY_COMPARISON, null),
            comparisonStart = preferences.getString(KEY_COMPARISON_START, null),
            comparisonEnd = preferences.getString(KEY_COMPARISON_END, null),
            sameDayToDate = if (preferences.contains(KEY_SAME_DAY)) preferences.getBoolean(KEY_SAME_DAY, true) else null,
            scopeAccountId = preferences.getString(KEY_SCOPE_ACCOUNT, null),
            hideInvestments = if (preferences.contains(KEY_HIDE_INVESTMENTS)) preferences.getBoolean(KEY_HIDE_INVESTMENTS, false) else null,
            scopeAccountIds = preferences.getString(KEY_SCOPE_ACCOUNTS, null)
        )
    }

    fun set(choice: SpendChoice): Unit {
        val period: PeriodChoice = choice.period
        val comparison: ComparisonChoice = choice.comparison
        preferences.edit {
            putString(KEY_PERIOD, SpendChoice.periodKey(period))
            putString(KEY_PERIOD_START, (period as? PeriodChoice.Custom)?.start?.toString())
            putString(KEY_PERIOD_END, (period as? PeriodChoice.Custom)?.endInclusive?.toString())
            putString(KEY_COMPARISON, SpendChoice.comparisonKey(comparison))
            putString(KEY_COMPARISON_START, (comparison as? ComparisonChoice.Custom)?.start?.toString())
            putString(KEY_COMPARISON_END, (comparison as? ComparisonChoice.Custom)?.endInclusive?.toString())
            putBoolean(KEY_SAME_DAY, choice.sameDayToDate)
            putString(KEY_SCOPE_ACCOUNT, (choice.scope as? SpendScope.Account)?.accountId)
            putString(KEY_SCOPE_ACCOUNTS, (choice.scope as? SpendScope.Selected)?.accountIds?.joinToString(","))
            putBoolean(KEY_HIDE_INVESTMENTS, choice.hideInvestments)
        }
    }

    companion object {
        private const val PREFS_NAME: String = "ftracker_prefs"
        private const val KEY_PERIOD: String = "insights_period"
        private const val KEY_PERIOD_START: String = "insights_period_start"
        private const val KEY_PERIOD_END: String = "insights_period_end"
        private const val KEY_COMPARISON: String = "insights_comparison"
        private const val KEY_COMPARISON_START: String = "insights_comparison_start"
        private const val KEY_COMPARISON_END: String = "insights_comparison_end"
        private const val KEY_SAME_DAY: String = "insights_same_day_to_date"
        private const val KEY_SCOPE_ACCOUNT: String = "insights_scope_account"
        private const val KEY_SCOPE_ACCOUNTS: String = "insights_scope_accounts"
        private const val KEY_HIDE_INVESTMENTS: String = "insights_hide_investments"
    }
}
