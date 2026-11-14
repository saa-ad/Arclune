package com.arclune

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.arclune.data.download.DownloadReconciler
import com.arclune.domain.repository.SettingsRepository
import com.arclune.ui.navigation.ArcluneNavGraph
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var downloadReconciler: DownloadReconciler

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Native starting window (Theme.Arclune.Starting): static Midnight +
        // Arclune mark, system-rendered before Compose exists. Exits on the
        // first frame. No keep condition: zero added delay.
        installSplashScreen()
        enableEdgeToEdge()

        val verification = com.arclune.security.ReleaseCertificateVerifier.verify(this)
        if (verification is com.arclune.security.ReleaseCertificateVerifier.VerificationResult.Failure) {
            setContent {
                com.arclune.security.IntegrityFailureScreen()
            }
            return
        }

        lifecycleScope.launch(Dispatchers.IO) {

            try {
                downloadReconciler.reconcile()
            } catch (e: Exception) {
                Log.e("MainActivity", "Download reconciliation failed", e)
            }
        }

        setContent {
            val themeMode by settingsRepository.themeMode.collectAsStateWithLifecycle(
                initialValue = ArcluneThemeVariant.CRIMSON.id
            )
            val isDarkTheme by settingsRepository.isDarkTheme.collectAsStateWithLifecycle(
                initialValue = true
            )
            val hasCompletedOnboarding by settingsRepository.hasCompletedOnboarding.collectAsStateWithLifecycle(
                initialValue = settingsRepository.isCompletedOnboardingSync()
            )
            val variant = ArcluneThemeVariant.fromPersisted(themeMode)
            val effectiveDark = if (variant == ArcluneThemeVariant.CRIMSON) isDarkTheme else variant.defaultDarkTheme
            ArcluneTheme(variant = variant, darkTheme = effectiveDark) {
                if (!hasCompletedOnboarding) {
                    com.arclune.ui.onboarding.OnboardingScreen(
                        onFinish = {
                            lifecycleScope.launch {
                                settingsRepository.setCompletedOnboarding(true)
                            }
                        }
                    )
                } else {
                    ArcluneNavGraph()
                }
            }
        }
    }
}
