package com.ftracker.mobile.core.notifications

import android.content.Context
import android.content.SharedPreferences

object CaptureHeartbeat {
    private const val PREFS_NAME: String = "ftracker_prefs"
    private const val KEY_CONNECTED_AT: String = "listener_connected_at"
    private const val KEY_DISCONNECTED_AT: String = "listener_disconnected_at"

    fun isLikelyAlive(
        enabledInSettings: Boolean,
        connectedAtEpochMs: Long,
        disconnectedAtEpochMs: Long
    ): Boolean {
        return enabledInSettings && connectedAtEpochMs >= disconnectedAtEpochMs
    }

    fun markConnected(context: Context): Unit {
        write(context, KEY_CONNECTED_AT, System.currentTimeMillis())
    }

    fun markDisconnected(context: Context): Unit {
        write(context, KEY_DISCONNECTED_AT, System.currentTimeMillis())
    }

    fun connectedAtEpochMs(context: Context): Long {
        return prefs(context).getLong(KEY_CONNECTED_AT, 0L)
    }

    fun disconnectedAtEpochMs(context: Context): Long {
        return prefs(context).getLong(KEY_DISCONNECTED_AT, 0L)
    }

    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun write(context: Context, key: String, value: Long): Unit {
        prefs(context).edit().putLong(key, value).apply()
    }
}
