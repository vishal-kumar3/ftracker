package com.ftracker.mobile.feature.onboarding

import android.content.Context
import androidx.core.content.edit

object FirstRunGate {
    fun shouldShow(
        hasNotificationAccess: Boolean,
        hasLedgerRows: Boolean,
        hasBeenSeen: Boolean
    ): Boolean {
        return !hasNotificationAccess && !hasLedgerRows && !hasBeenSeen
    }
}

class FirstRunPreferences(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun hasBeenSeen(): Boolean {
        return preferences.getBoolean(KEY_FIRST_RUN_SEEN, false)
    }

    fun markSeen(): Unit {
        preferences.edit { putBoolean(KEY_FIRST_RUN_SEEN, true) }
    }

    private companion object {
        const val PREFS_NAME: String = "ftracker_prefs"
        const val KEY_FIRST_RUN_SEEN: String = "first_run_seen"
    }
}
