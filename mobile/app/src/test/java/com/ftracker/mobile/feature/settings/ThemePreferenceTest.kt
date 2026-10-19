package com.ftracker.mobile.feature.settings

import androidx.appcompat.app.AppCompatDelegate
import kotlin.test.Test
import kotlin.test.assertEquals

class ThemePreferenceTest {
    @Test
    fun systemMapsToFollowSystem(): Unit {
        val inputPreference: ThemePreference = ThemePreference.SYSTEM
        val actualNightMode: Int = inputPreference.toNightMode()
        val expectedNightMode: Int = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        assertEquals(expectedNightMode, actualNightMode)
    }

    @Test
    fun lightMapsToNightNo(): Unit {
        val inputPreference: ThemePreference = ThemePreference.LIGHT
        val actualNightMode: Int = inputPreference.toNightMode()
        val expectedNightMode: Int = AppCompatDelegate.MODE_NIGHT_NO
        assertEquals(expectedNightMode, actualNightMode)
    }

    @Test
    fun darkMapsToNightYes(): Unit {
        val inputPreference: ThemePreference = ThemePreference.DARK
        val actualNightMode: Int = inputPreference.toNightMode()
        val expectedNightMode: Int = AppCompatDelegate.MODE_NIGHT_YES
        assertEquals(expectedNightMode, actualNightMode)
    }

    @Test
    fun nullStoredValueIsSystem(): Unit {
        val inputStored: String? = null
        val actualPreference: ThemePreference = ThemePreference.fromStored(inputStored)
        val expectedPreference: ThemePreference = ThemePreference.SYSTEM
        assertEquals(expectedPreference, actualPreference)
    }

    @Test
    fun unknownStoredValueIsSystem(): Unit {
        val inputStored: String = "nope"
        val actualPreference: ThemePreference = ThemePreference.fromStored(inputStored)
        val expectedPreference: ThemePreference = ThemePreference.SYSTEM
        assertEquals(expectedPreference, actualPreference)
    }
}
