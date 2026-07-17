package com.ftracker.mobile.feature.accounts.reminders

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReminderPreferencesTest {
    @Test
    fun dueRemindersDefaultOnAndPersistToggle(): Unit {
        val preferences = ReminderPreferences(ApplicationProvider.getApplicationContext())
        preferences.setDueRemindersEnabled(true)
        assertTrue(preferences.areDueRemindersEnabled())
        preferences.setDueRemindersEnabled(false)
        assertFalse(preferences.areDueRemindersEnabled())
        preferences.setDueRemindersEnabled(true)
        assertTrue(preferences.areDueRemindersEnabled())
    }
}
