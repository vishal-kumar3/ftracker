package com.ftracker.mobile.feature.accounts.reminders

import android.content.Context
import android.content.SharedPreferences

/** Local toggle for statement due reminders. Default off until the user opts in. */
class ReminderPreferences(context: Context) {
    private val preferences: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun areDueRemindersEnabled(): Boolean {
        return preferences.getBoolean(KEY_DUE_REMINDERS_ENABLED, false)
    }

    fun setDueRemindersEnabled(isEnabled: Boolean): Unit {
        preferences.edit().putBoolean(KEY_DUE_REMINDERS_ENABLED, isEnabled).apply()
    }

    companion object {
        private const val PREFS_NAME: String = "ftracker_prefs"
        private const val KEY_DUE_REMINDERS_ENABLED: String = "due_reminders_enabled"
    }
}
