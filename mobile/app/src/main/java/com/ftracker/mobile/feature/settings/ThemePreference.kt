package com.ftracker.mobile.feature.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate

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

    fun set(preference: ThemePreference): Boolean {
        return preferences.edit().putString(KEY_THEME, preference.storageValue).commit()
    }

    companion object {
        private const val PREFS_NAME: String = "ftracker_prefs"
        private const val KEY_THEME: String = "app_theme"
    }
}
