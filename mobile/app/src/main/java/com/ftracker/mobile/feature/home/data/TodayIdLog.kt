package com.ftracker.mobile.feature.home.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.ftracker.mobile.feature.insights.domain.SpendPeriod

/**
 * Ids the user acted on today (IST), for Home's "approved today" and "removed today" lines.
 * Room cannot tell who approved or dismissed a row.
 */
class TodayIdLog(context: Context, prefsName: String) {
    private val preferences: SharedPreferences = context.applicationContext
        .getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun record(newIds: Collection<String>): Unit {
        val ids: Set<String> = idsToday() + newIds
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

    companion object {
        const val APPROVED_PREFS: String = "ftracker_approved_today"
        const val REMOVED_PREFS: String = "ftracker_removed_today"
        private const val KEY_DAY: String = "day"
        private const val KEY_IDS: String = "ids"
    }
}
