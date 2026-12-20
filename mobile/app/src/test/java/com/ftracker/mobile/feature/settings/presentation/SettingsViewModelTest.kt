package com.ftracker.mobile.feature.settings.presentation

import com.ftracker.mobile.core.network.InMemorySyncSessionStore
import com.ftracker.mobile.core.network.SyncSessionState
import com.ftracker.mobile.feature.settings.ThemePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val sessionStore: InMemorySyncSessionStore = InMemorySyncSessionStore()
    private val storedThemes: MutableList<ThemePreference> = mutableListOf()
    private val storedAutoFile: MutableList<Boolean> = mutableListOf()
    private lateinit var viewModel: SettingsViewModel

    @BeforeTest
    fun setUp(): Unit {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        // StateFlow drops an update equal to the current value. Start on Starting so Off is a real change.
        sessionStore.update(SyncSessionState.Starting)
        viewModel = SettingsViewModel(
            sessionStore = sessionStore,
            initialAreDueRemindersEnabled = false,
            initialIsFamiliarAutoFileEnabled = true,
            initialTheme = ThemePreference.SYSTEM,
            persistDueReminders = { _: Boolean -> },
            persistFamiliarAutoFile = { isEnabled: Boolean ->
                storedAutoFile.add(isEnabled)
            },
            persistTheme = { preference: ThemePreference ->
                storedThemes.add(preference)
            },
            startSync = {},
            stopSync = {},
        )
    }

    @AfterTest
    fun tearDown(): Unit {
        Dispatchers.resetMain()
    }

    @Test
    fun darkThemeSurvivesActiveSession(): Unit {
        viewModel.onEvent(SettingsEvent.SetTheme(preference = ThemePreference.DARK))
        val inputState: SyncSessionState = SyncSessionState.Active(
            pin = "1234",
            baseUrl = "http://127.0.0.1:8080/",
            serviceName = "Ftracker"
        )
        sessionStore.update(inputState)
        val actualState: SettingsUiState = viewModel.uiState.value
        val expectedTheme: ThemePreference = ThemePreference.DARK
        assertEquals(expectedTheme, actualState.themePreference)
        assertEquals(expectedTheme, storedThemes.single())
        assertEquals(false, actualState.isStartEnabled)
        assertEquals(true, actualState.isStopEnabled)
    }

    @Test
    fun darkThemeSurvivesStoppingSession(): Unit {
        viewModel.onEvent(SettingsEvent.SetTheme(preference = ThemePreference.DARK))
        val inputState: SyncSessionState = SyncSessionState.Stopping
        sessionStore.update(inputState)
        val actualState: SettingsUiState = viewModel.uiState.value
        val expectedTheme: ThemePreference = ThemePreference.DARK
        assertEquals(expectedTheme, actualState.themePreference)
        assertEquals(expectedTheme, storedThemes.single())
        assertEquals(false, actualState.isStartEnabled)
        assertEquals(false, actualState.isStopEnabled)
    }

    @Test
    fun darkThemeSurvivesOffSession(): Unit {
        viewModel.onEvent(SettingsEvent.SetTheme(preference = ThemePreference.DARK))
        val inputState: SyncSessionState = SyncSessionState.Off
        sessionStore.update(inputState)
        val actualState: SettingsUiState = viewModel.uiState.value
        val expectedTheme: ThemePreference = ThemePreference.DARK
        assertEquals(expectedTheme, actualState.themePreference)
        assertEquals(expectedTheme, storedThemes.single())
        assertEquals(true, actualState.isStartEnabled)
        assertEquals(false, actualState.isStopEnabled)
    }

    @Test
    fun darkThemeSurvivesErrorSession(): Unit {
        viewModel.onEvent(SettingsEvent.SetTheme(preference = ThemePreference.DARK))
        val inputState: SyncSessionState = SyncSessionState.Error(message = "port in use")
        sessionStore.update(inputState)
        val actualState: SettingsUiState = viewModel.uiState.value
        val expectedTheme: ThemePreference = ThemePreference.DARK
        assertEquals(expectedTheme, actualState.themePreference)
        assertEquals(expectedTheme, storedThemes.single())
        assertEquals(true, actualState.isStartEnabled)
        assertEquals(false, actualState.isStopEnabled)
    }

    @Test
    fun autoFileTogglePersistsAndSurvivesSessionChange(): Unit {
        viewModel.onEvent(SettingsEvent.SetFamiliarAutoFileEnabled(isEnabled = false))
        sessionStore.update(SyncSessionState.Off)
        val actualState: SettingsUiState = viewModel.uiState.value
        assertEquals(false, actualState.isFamiliarAutoFileEnabled)
        assertEquals(false, storedAutoFile.single())
    }
}
