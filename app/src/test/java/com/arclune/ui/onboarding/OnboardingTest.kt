package com.arclune.ui.onboarding

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.arclune.data.repository.SettingsRepositoryImpl
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class OnboardingTest {

    private lateinit var context: Context
    private lateinit var repository: SettingsRepositoryImpl

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        val prefs = context.getSharedPreferences("arclune_settings", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        repository = SettingsRepositoryImpl(context)
    }

    @Test
    fun freshInstall_hasCompletedOnboardingDefaultsToFalse() = runTest {
        assertThat(repository.isCompletedOnboardingSync()).isFalse()
        assertThat(repository.hasCompletedOnboarding.first()).isFalse()
    }

    @Test
    fun completingOnboarding_persistsAndEmitsTrue() = runTest {
        assertThat(repository.isCompletedOnboardingSync()).isFalse()

        repository.setCompletedOnboarding(true)

        assertThat(repository.isCompletedOnboardingSync()).isTrue()
        assertThat(repository.hasCompletedOnboarding.first()).isTrue()

        // Verify fresh repository instance reads persisted flag
        val freshRepo = SettingsRepositoryImpl(context)
        assertThat(freshRepo.isCompletedOnboardingSync()).isTrue()
        assertThat(freshRepo.hasCompletedOnboarding.first()).isTrue()
    }

    @Test
    fun onboardingViewModel_marksCompletionInRepository() = runTest {
        val viewModel = OnboardingViewModel(repository)
        assertThat(viewModel.hasCompletedOnboarding.value).isFalse()

        viewModel.completeOnboarding()

        assertThat(repository.isCompletedOnboardingSync()).isTrue()
        assertThat(repository.hasCompletedOnboarding.first()).isTrue()
    }

    @Test
    fun legacyThemes_safelyNormalizeToCrimson() = runTest {
        for (legacy in listOf("aero", "midnight", "sketch", "UNKNOWN", "DARK", "LIGHT")) {
            repository.setThemeMode(legacy)
            assertThat(repository.themeMode.first()).isEqualTo("crimson")
        }
    }
}
