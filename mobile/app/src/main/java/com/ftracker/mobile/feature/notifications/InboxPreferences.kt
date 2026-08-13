package com.ftracker.mobile.feature.notifications

import android.content.Context
import android.content.SharedPreferences

class InboxPreferences(context: Context) {
    private val preferences: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isCompactView(): Boolean {
        return preferences.getBoolean(KEY_COMPACT_VIEW, false)
    }

    fun setCompactView(isCompact: Boolean): Unit {
        preferences.edit().putBoolean(KEY_COMPACT_VIEW, isCompact).apply()
    }

    companion object {
        private const val PREFS_NAME: String = "ftracker_prefs"
        private const val KEY_COMPACT_VIEW: String = "inbox_compact_view"
    }
}
