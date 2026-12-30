package com.arclune.ui.settings

import com.arclune.BuildConfig
import com.arclune.domain.repository.SettingsRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsAndHelpCenterTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeSettingsRepo : SettingsRepository {
        private val theme = MutableStateFlow("crimson")
        private val dark = MutableStateFlow(true)
        private val visEnabled = MutableStateFlow(true)
        private val visMode = MutableStateFlow(0)
        private val visSens = MutableStateFlow(1.0f)
        private val autoQueue = MutableStateFlow(true)
        private val reducedMotion = MutableStateFlow(false)

        override val themeMode: Flow<String> = theme
        override val isDarkTheme: Flow<Boolean> = dark
        override val isVisualizerEnabled: Flow<Boolean> = visEnabled
        override val visualizerModeIndex: Flow<Int> = visMode
        override val visualizerSensitivity: Flow<Float> = visSens
        override val autoQueueSimilarEnabled: Flow<Boolean> = autoQueue
        override val reducedMotionEnabled: Flow<Boolean> = reducedMotion

        override suspend fun setThemeMode(mode: String) { theme.value = mode }
        override suspend fun setDarkTheme(isDark: Boolean) { dark.value = isDark }
        override suspend fun setVisualizerEnabled(enabled: Boolean) { visEnabled.value = enabled }
        override suspend fun setVisualizerModeIndex(index: Int) { visMode.value = index }
        override suspend fun setVisualizerSensitivity(sensitivity: Float) { visSens.value = sensitivity }
        override suspend fun setAutoQueueSimilarEnabled(enabled: Boolean) { autoQueue.value = enabled }
        override suspend fun setReducedMotionEnabled(enabled: Boolean) { reducedMotion.value = enabled }
    }

    @Test
    fun settingsUiState_usesCanonicalBuildConfigVersion() = runTest(testDispatcher) {
        val vm = SettingsViewModel(FakeSettingsRepo())
        advanceUntilIdle()

        val state = vm.uiState.value
        assertThat(state.appVersion).isEqualTo(BuildConfig.VERSION_NAME)
        assertThat(state.appVersion).isEqualTo("2.1.0")
        assertThat(state.buildNumber).isEqualTo(BuildConfig.VERSION_CODE.toString())
        assertThat(state.buildNumber).isEqualTo("3")
        assertThat(state.applicationId).isEqualTo(BuildConfig.APPLICATION_ID)
        assertThat(state.databaseSchemaVersion).isEqualTo(14)
        assertThat(state.downloadPath).contains(BuildConfig.APPLICATION_ID)
    }

    @Test
    fun settingsViewModel_persistsAutoQueueAndReducedMotionToggles() = runTest(testDispatcher) {
        val repo = FakeSettingsRepo()
        val vm = SettingsViewModel(repo)
        advanceUntilIdle()

        assertThat(vm.uiState.value.autoQueueSimilarEnabled).isTrue()
        assertThat(vm.uiState.value.reducedMotionEnabled).isFalse()

        vm.setAutoQueueSimilarEnabled(false)
        vm.setReducedMotionEnabled(true)
        advanceUntilIdle()

        assertThat(vm.uiState.value.autoQueueSimilarEnabled).isFalse()
        assertThat(vm.uiState.value.reducedMotionEnabled).isTrue()
    }

    @Test
    fun formatStorageBytes_formatsUnitsClearly() {
        assertThat(SettingsViewModel.formatStorageBytes(0L)).isEqualTo("0 B")
        assertThat(SettingsViewModel.formatStorageBytes(512L)).isEqualTo("512 B")
        assertThat(SettingsViewModel.formatStorageBytes(2048L)).isEqualTo("2.0 KB")
        assertThat(SettingsViewModel.formatStorageBytes(3L * 1024L * 1024L)).isEqualTo("3.0 MB")
    }

    @Test
    fun helpCatalog_containsUniqueCompleteRealTopics() {
        val topics = ArcluneHelpCatalog.topics
        assertThat(topics).isNotEmpty()
        assertThat(topics.map { it.id }.distinct().size).isEqualTo(topics.size)
        topics.forEach { topic ->
            assertThat(topic.title).isNotEmpty()
            assertThat(topic.category).isNotEmpty()
            assertThat(topic.summary).isNotEmpty()
            assertThat(topic.steps).isNotEmpty()
        }
        val ids = topics.map { it.id }.toSet()
        assertThat(ids).containsAtLeast("home", "search", "playlists", "bookmarks", "player_queue", "downloads")
    }
}
