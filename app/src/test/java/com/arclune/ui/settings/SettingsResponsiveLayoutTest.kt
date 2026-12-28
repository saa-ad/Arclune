package com.arclune.ui.settings

import android.content.res.Configuration
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import com.arclune.domain.repository.SettingsRepository
import com.arclune.ui.theme.ArcluneTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SettingsResponsiveLayoutTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeSettingsRepository : SettingsRepository {
        private val theme = MutableStateFlow("crimson")
        private val dark = MutableStateFlow(true)
        private val visEnabled = MutableStateFlow(true)
        private val visMode = MutableStateFlow(0)
        private val visSens = MutableStateFlow(1.0f)

        override val themeMode: Flow<String> = theme
        override val isDarkTheme: Flow<Boolean> = dark
        override val isVisualizerEnabled: Flow<Boolean> = visEnabled
        override val visualizerModeIndex: Flow<Int> = visMode
        override val visualizerSensitivity: Flow<Float> = visSens
        override suspend fun setThemeMode(mode: String) { theme.value = mode }
        override suspend fun setDarkTheme(isDark: Boolean) { dark.value = isDark }
        override suspend fun setVisualizerEnabled(enabled: Boolean) { visEnabled.value = enabled }
        override suspend fun setVisualizerModeIndex(index: Int) { visMode.value = index }
        override suspend fun setVisualizerSensitivity(sensitivity: Float) { visSens.value = sensitivity }
    }

    @Test
    fun shouldUsePairedSettingsLayout_adaptsAcrossPhoneTabletAndLandscape() {
        assertThat(shouldUsePairedSettingsLayout(screenWidthDp = 360, isLandscape = false)).isFalse()
        assertThat(shouldUsePairedSettingsLayout(screenWidthDp = 411, isLandscape = false)).isFalse()
        assertThat(shouldUsePairedSettingsLayout(screenWidthDp = 599, isLandscape = false)).isFalse()
        assertThat(shouldUsePairedSettingsLayout(screenWidthDp = 600, isLandscape = false)).isTrue()
        assertThat(shouldUsePairedSettingsLayout(screenWidthDp = 840, isLandscape = false)).isTrue()
        assertThat(shouldUsePairedSettingsLayout(screenWidthDp = 560, isLandscape = true)).isTrue()
        assertThat(shouldUsePairedSettingsLayout(screenWidthDp = 480, isLandscape = true)).isFalse()
    }

    @Test
    fun settingsScreen_rendersAndPersistsState_onBothPhoneAndWideWidths() = runTest(testDispatcher) {
        val repo = FakeSettingsRepository()
        val vm = SettingsViewModel(repo)
        testDispatcher.scheduler.advanceUntilIdle()

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            val wideConfig = Configuration(activity.resources.configuration).apply {
                screenWidthDp = 720
                orientation = Configuration.ORIENTATION_PORTRAIT
            }
            activity.setContent {
                CompositionLocalProvider(LocalConfiguration provides wideConfig) {
                    ArcluneTheme {
                        SettingsScreen(viewModel = vm)
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()

            vm.setVisualizerEnabled(false)
            testDispatcher.scheduler.advanceUntilIdle()
            assertThat(vm.uiState.value.isVisualizerEnabled).isFalse()

            val phoneConfig = Configuration(activity.resources.configuration).apply {
                screenWidthDp = 411
                orientation = Configuration.ORIENTATION_PORTRAIT
            }
            activity.setContent {
                CompositionLocalProvider(LocalConfiguration provides phoneConfig) {
                    ArcluneTheme {
                        SettingsScreen(viewModel = vm)
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()

            vm.setVisualizerEnabled(true)
            testDispatcher.scheduler.advanceUntilIdle()
            assertThat(vm.uiState.value.isVisualizerEnabled).isTrue()
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
}
