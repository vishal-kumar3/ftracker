package com.ftracker.mobile.feature.settings

import androidx.appcompat.app.AppCompatDelegate
import kotlin.test.Test
import kotlin.test.assertEquals

class ThemePreferenceTest {
    @Test
    fun nightModeMappingAndDefault(): Unit {
        assertEquals(
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            ThemePreference.SYSTEM.toNightMode()
        )
        assertEquals(AppCompatDelegate.MODE_NIGHT_NO, ThemePreference.LIGHT.toNightMode())
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, ThemePreference.DARK.toNightMode())
        assertEquals(ThemePreference.SYSTEM, ThemePreference.fromStored(null))
        assertEquals(ThemePreference.SYSTEM, ThemePreference.fromStored("system"))
        assertEquals(ThemePreference.LIGHT, ThemePreference.fromStored("light"))
        assertEquals(ThemePreference.DARK, ThemePreference.fromStored("dark"))
        assertEquals(ThemePreference.SYSTEM, ThemePreference.fromStored("nope"))
    }
}
