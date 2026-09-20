package com.arclune.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.ui.theme.ArcluneTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState = viewModel.uiState.collectAsStateWithLifecycle().value

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ArcluneTheme.colors.primaryBg,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = ArcluneTheme.colors.textPrimary
                        )
                    }
                },
                title = {
                    Text(
                        text = "About",
                        style = MaterialTheme.typography.titleLarge,
                        color = ArcluneTheme.colors.textPrimary
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ArcluneTheme.colors.primaryBg
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(ArcluneTheme.spacing.large)
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = ArcluneTheme.colors.accent,
                modifier = Modifier.padding(bottom = ArcluneTheme.spacing.small)
            )
            Text(
                text = "ARCLUNE",
                style = MaterialTheme.typography.headlineMedium,
                color = ArcluneTheme.colors.textPrimary
            )
            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraSmall))
            Text(
                text = "Version ${uiState.appVersion}",
                style = MaterialTheme.typography.bodyMedium,
                color = ArcluneTheme.colors.textSecondary
            )
            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.large))
            Text(
                text = "Offline-first music playback with local media, authorized discovery, synchronized lyrics, and real-time visualization.",
                style = MaterialTheme.typography.bodyLarge,
                color = ArcluneTheme.colors.textPrimary
            )
            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))
            Text(
                text = "No ads. No unnecessary network dependency.",
                style = MaterialTheme.typography.bodyMedium,
                color = ArcluneTheme.colors.textSecondary
            )
        }
    }
}
