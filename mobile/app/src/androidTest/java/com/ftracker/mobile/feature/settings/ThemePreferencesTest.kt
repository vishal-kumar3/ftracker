package com.ftracker.mobile.feature.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ThemePreferencesTest {
    private lateinit var preferences: SharedPreferences
    private var hadThemeKey: Boolean = false
    private var savedTheme: String? = null

    @Before
    fun saveAppTheme(): Unit {
        val context: Context = ApplicationProvider.getApplicationContext()
        preferences = context.getSharedPreferences("ftracker_prefs", Context.MODE_PRIVATE)
        hadThemeKey = preferences.contains("app_theme")
        savedTheme = preferences.getString("app_theme", null)
    }

    @After
    fun restoreAppTheme(): Unit {
        val editor: SharedPreferences.Editor = preferences.edit()
        if (hadThemeKey) {
            editor.putString("app_theme", savedTheme)
        } else {
            editor.remove("app_theme")
        }
        editor.commit()
    }

    @Test
    fun missingValueDefaultsToSystem(): Unit {
        preferences.edit().remove("app_theme").commit()
        val context: Context = ApplicationProvider.getApplicationContext()
        val actualPreference: ThemePreference = ThemePreferences(context).get()
        val expectedPreference: ThemePreference = ThemePreference.SYSTEM
        assertEquals(expectedPreference, actualPreference)
    }

    @Test
    fun setThenGetRoundTripsDarkAndLight(): Unit {
        val context: Context = ApplicationProvider.getApplicationContext()
        val themePreferences: ThemePreferences = ThemePreferences(context)
        val inputDark: ThemePreference = ThemePreference.DARK
        themePreferences.set(inputDark)
        val actualDark: ThemePreference = ThemePreferences(context).get()
        val expectedDark: ThemePreference = ThemePreference.DARK
        assertEquals(expectedDark, actualDark)
        val inputLight: ThemePreference = ThemePreference.LIGHT
        themePreferences.set(inputLight)
        val actualLight: ThemePreference = themePreferences.get()
        val expectedLight: ThemePreference = ThemePreference.LIGHT
        assertEquals(expectedLight, actualLight)
    }
}
