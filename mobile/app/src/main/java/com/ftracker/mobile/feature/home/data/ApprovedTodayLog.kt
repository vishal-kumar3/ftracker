package com.ftracker.mobile.feature.home.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.ftracker.mobile.feature.insights.domain.SpendPeriod

/** Ids the user approved today (IST), for Home's "approved today" line. No approval time is stored in Room. */
class ApprovedTodayLog(context: Context) {
    private val preferences: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun record(transactionId: String): Unit {
        val ids: Set<String> = idsToday() + transactionId
        preferences.edit {
            putString(KEY_DAY, today())
            putStringSet(KEY_IDS, ids)
        }
    }

    fun idsToday(): Set<String> {
        if (preferences.getString(KEY_DAY, null) != today()) {
            return emptySet()
        }
        return preferences.getStringSet(KEY_IDS, null)?.toSet().orEmpty()
    }

    private fun today(): String = SpendPeriod.istDate(System.currentTimeMillis()).toString()

    private companion object {
        const val PREFS_NAME: String = "ftracker_approved_today"
        const val KEY_DAY: String = "day"
        const val KEY_IDS: String = "ids"
    }
}
