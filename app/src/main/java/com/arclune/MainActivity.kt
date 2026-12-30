package com.arclune

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.arclune.data.download.DownloadReconciler
import com.arclune.domain.repository.SettingsRepository
import com.arclune.ui.navigation.ArcluneNavGraph
import com.arclune.ui.player.PlayerExpansionHub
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

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        Log.i("MainActivity", "POST_NOTIFICATIONS permission granted=$isGranted")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Native starting window (Theme.Arclune.Starting): static Midnight +
        // Arclune mark, system-rendered before Compose exists. Exits on the
        // first frame. No keep condition: zero added delay.
        installSplashScreen()
        enableEdgeToEdge()

        val app = application as? ArcluneApplication
        val verification = app?.verificationResult
            ?: com.arclune.security.ReleaseCertificateVerifier.verify(this)
        if (verification is com.arclune.security.ReleaseCertificateVerifier.VerificationResult.Failure) {
            setContent {
                com.arclune.security.IntegrityFailureScreen()
            }
            return
        }

        requestNotificationPermissionIfNeeded()
        handleIntent(intent)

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
            val userReducedMotion by settingsRepository.reducedMotionEnabled.collectAsStateWithLifecycle(
                initialValue = settingsRepository.isReducedMotionEnabledSync()
            )
            val variant = ArcluneThemeVariant.fromPersisted(themeMode)
            val effectiveDark = if (variant == ArcluneThemeVariant.CRIMSON) isDarkTheme else variant.defaultDarkTheme
            ArcluneTheme(
                variant = variant,
                darkTheme = effectiveDark,
                userReducedMotion = userReducedMotion
            ) {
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == PlayerExpansionHub.ACTION_EXPAND_PLAYER) {
            PlayerExpansionHub.requestExpand()
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
