package com.ftracker.mobile.feature.settings

import android.app.UiModeManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit

/** System default, light, or dark. Missing and unknown stored values are system. */
enum class ThemePreference(val storageValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    fun toNightMode(): Int {
        return when (this) {
            SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            DARK -> AppCompatDelegate.MODE_NIGHT_YES
        }
    }

    /**
     * Applies this choice to AppCompat and, on Android 12+, to the system splash
     * so the starting window matches the app instead of the phone's night mode.
     */
    fun applyTo(context: Context): Unit {
        AppCompatDelegate.setDefaultNightMode(toNightMode())
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return
        }
        context.getSystemService(UiModeManager::class.java)
            ?.setApplicationNightMode(toApplicationNightMode())
    }

    private fun toApplicationNightMode(): Int {
        return when (this) {
            SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            LIGHT -> UiModeManager.MODE_NIGHT_NO
            DARK -> UiModeManager.MODE_NIGHT_YES
        }
    }

    companion object {
        fun fromStored(value: String?): ThemePreference {
            return entries.firstOrNull { preference -> preference.storageValue == value } ?: SYSTEM
        }
    }
}

/** Theme choice in the existing `ftracker_prefs` store used by Settings. */
class ThemePreferences(context: Context) {
    private val preferences: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun get(): ThemePreference {
        return ThemePreference.fromStored(preferences.getString(KEY_THEME, null))
    }

    fun set(preference: ThemePreference): Unit {
        preferences.edit { putString(KEY_THEME, preference.storageValue) }
    }

    companion object {
        private const val PREFS_NAME: String = "ftracker_prefs"
        private const val KEY_THEME: String = "app_theme"
    }
}
