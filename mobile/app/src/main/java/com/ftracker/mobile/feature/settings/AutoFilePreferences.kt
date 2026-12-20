package com.ftracker.mobile.feature.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** Whether capture may skip Inbox for spends that match prior approvals. */
class AutoFilePreferences(context: Context) {
    private val preferences: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isFamiliarAutoFileEnabled(): Boolean {
        return preferences.getBoolean(KEY_AUTO_FILE_FAMILIAR, true)
    }

    fun setFamiliarAutoFileEnabled(isEnabled: Boolean): Unit {
        preferences.edit { putBoolean(KEY_AUTO_FILE_FAMILIAR, isEnabled) }
    }

    companion object {
        private const val PREFS_NAME: String = "ftracker_prefs"
        private const val KEY_AUTO_FILE_FAMILIAR: String = "inbox_auto_file_familiar"
    }
}
