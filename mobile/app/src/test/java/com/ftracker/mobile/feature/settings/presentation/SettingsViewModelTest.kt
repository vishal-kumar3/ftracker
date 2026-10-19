package com.ftracker.mobile.feature.settings.presentation

import android.app.Application
import com.ftracker.mobile.core.network.InMemorySyncSessionStore
import com.ftracker.mobile.core.network.SyncSessionState
import com.ftracker.mobile.feature.settings.ThemePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.lang.reflect.Field
import java.lang.reflect.Method
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val sessionStore: InMemorySyncSessionStore = InMemorySyncSessionStore()
    private val storedThemes: MutableList<ThemePreference> = mutableListOf()
    private lateinit var viewModel: SettingsViewModel

    @BeforeTest
    fun setUp(): Unit {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = SettingsViewModel(
            application = applicationWithoutAndroidRuntime(),
            sessionStore = sessionStore,
            initialAreDueRemindersEnabled = false,
            initialTheme = ThemePreference.SYSTEM,
            persistDueReminders = { _: Boolean -> },
            persistTheme = { preference: ThemePreference ->
                storedThemes.add(preference)
            },
        )
    }

    @AfterTest
    fun tearDown(): Unit {
        Dispatchers.resetMain()
    }

    @Test
    fun setThemeDarkSurvivesSyncStart(): Unit {
        val inputPreference: ThemePreference = ThemePreference.DARK
        viewModel.onEvent(SettingsEvent.SetTheme(preference = inputPreference))
        val actualTheme: ThemePreference = viewModel.uiState.value.themePreference
        val expectedTheme: ThemePreference = ThemePreference.DARK
        assertEquals(expectedTheme, actualTheme)
        sessionStore.update(
            SyncSessionState.Active(
                pin = "1234",
                baseUrl = "http://127.0.0.1:8080/",
                serviceName = "Ftracker"
            )
        )
        val actualAfterStart: ThemePreference = viewModel.uiState.value.themePreference
        assertEquals(expectedTheme, actualAfterStart)
        assertEquals(expectedTheme, storedThemes.single())
        assertEquals(true, viewModel.uiState.value.isStopEnabled)
    }

    private companion object {
        /** Unit tests link android.jar, whose Application() throws Stub!. */
        fun applicationWithoutAndroidRuntime(): Application {
            val unsafeClass: Class<*> = Class.forName("sun.misc.Unsafe")
            val field: Field = unsafeClass.getDeclaredField("theUnsafe")
            field.isAccessible = true
            val unsafe: Any = checkNotNull(field.get(null))
            val allocate: Method = unsafeClass.getMethod("allocateInstance", Class::class.java)
            return allocate.invoke(unsafe, Application::class.java) as Application
        }
    }
}
