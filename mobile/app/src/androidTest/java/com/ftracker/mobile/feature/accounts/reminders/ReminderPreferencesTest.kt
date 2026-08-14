package com.ftracker.mobile.feature.accounts.reminders

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReminderPreferencesTest {
    @Test
    fun dueRemindersDefaultOffAndPersistToggle(): Unit {
        val context: Context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("ftracker_prefs", Context.MODE_PRIVATE)
            .edit()
            .remove("due_reminders_enabled")
            .commit()
        val preferences = ReminderPreferences(context)
        assertFalse(preferences.areDueRemindersEnabled())
        preferences.setDueRemindersEnabled(true)
        assertTrue(preferences.areDueRemindersEnabled())
        preferences.setDueRemindersEnabled(false)
        assertFalse(preferences.areDueRemindersEnabled())
    }
}
