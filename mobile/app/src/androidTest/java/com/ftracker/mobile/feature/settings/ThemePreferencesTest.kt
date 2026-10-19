package com.ftracker.mobile.feature.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ThemePreferencesTest {
    @Test
    fun setAndGetRoundTripsStoredTheme(): Unit {
        val context: Context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("ftracker_prefs", Context.MODE_PRIVATE)
            .edit()
            .remove("app_theme")
            .commit()
        val preferences: ThemePreferences = ThemePreferences(context)
        val actualDefault: ThemePreference = preferences.get()
        val expectedDefault: ThemePreference = ThemePreference.SYSTEM
        assertEquals(expectedDefault, actualDefault)
        val inputPreference: ThemePreference = ThemePreference.DARK
        preferences.set(inputPreference)
        val actualPreference: ThemePreference = ThemePreferences(context).get()
        assertEquals(inputPreference, actualPreference)
        preferences.set(ThemePreference.LIGHT)
        val actualLight: ThemePreference = preferences.get()
        assertEquals(ThemePreference.LIGHT, actualLight)
    }
}
