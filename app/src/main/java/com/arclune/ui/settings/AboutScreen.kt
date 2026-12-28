package com.arclune.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.ui.components.ArcluneIconButton
import com.arclune.ui.theme.ArcluneTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState = viewModel.uiState.collectAsStateWithLifecycle().value
    val scrollState = rememberScrollState()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        // Transparent: shared atmospheric background (NavGraph root) shows through.
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    ArcluneIconButton(
                        onClick = onNavigateBack,
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        customButtonSize = 36.dp,
                        customIconSize = 18.dp,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                },
                title = {
                    Text(
                        text = "About ARCLUNE",
                        style = MaterialTheme.typography.titleLarge,
                        color = ArcluneTheme.colors.textPrimary,
                        fontWeight = FontWeight.Medium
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
                .verticalScroll(scrollState)
                .padding(ArcluneTheme.spacing.large),
            verticalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.large)
        ) {
            // Header card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(ArcluneTheme.cornerRadius.medium),
                colors = CardDefaults.cardColors(
                    containerColor = ArcluneTheme.colors.secondaryBg.copy(alpha = 0.7f)
                ),
                border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.6f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(ArcluneTheme.spacing.large)
                ) {
                    com.arclune.ui.branding.ArcluneSymbol(
                        size = 48.dp,
                        variant = com.arclune.ui.branding.ArcluneBrandVariant.CRIMSON
                    )
                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
                    com.arclune.ui.branding.ArcluneWordmark(
                        fontSize = 22.sp,
                        letterSpacing = 6.sp,
                        color = ArcluneTheme.colors.textPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    com.arclune.ui.branding.ArcluneTagline(
                        fontSize = 9.5.sp,
                        letterSpacing = 3.sp,
                        color = ArcluneTheme.colors.accent
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Version ${uiState.appVersion} (Build ${uiState.buildNumber})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))
                    Text(
                        text = "Offline-first audio experience with real-time audio visualization, synchronized word-by-word lyrics, and authorized open music catalog discovery.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textSecondary
                    )
                }
            }

            // Developer card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(ArcluneTheme.cornerRadius.medium),
                colors = CardDefaults.cardColors(
                    containerColor = ArcluneTheme.colors.secondaryBg.copy(alpha = 0.7f)
                ),
                border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.6f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(ArcluneTheme.spacing.large)
                ) {
                    Text(
                        text = "Developer & Architecture",
                        style = MaterialTheme.typography.titleMedium,
                        color = ArcluneTheme.colors.textPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Developer",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ArcluneTheme.colors.textMuted
                        )
                        Text(
                            text = "0.omni_man.0",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ArcluneTheme.colors.textPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Designer",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ArcluneTheme.colors.textMuted
                        )
                        Text(
                            text = "Saaaaad",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ArcluneTheme.colors.textPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // Technology Credits card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(ArcluneTheme.cornerRadius.medium),
                colors = CardDefaults.cardColors(
                    containerColor = ArcluneTheme.colors.secondaryBg.copy(alpha = 0.7f)
                ),
                border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.6f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(ArcluneTheme.spacing.large)
                ) {
                    Text(
                        text = "Technology Stack",
                        style = MaterialTheme.typography.titleMedium,
                        color = ArcluneTheme.colors.textPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
                    CreditRow(name = "Jetpack Compose & Material 3", role = "Declarative reactive UI framework")
                    CreditRow(name = "AndroidX Media3 & ExoPlayer", role = "Audio pipeline and media session")
                    CreditRow(name = "Room SQLite Database", role = "Offline persistent library and playlist storage")
                    CreditRow(name = "Kotlin Coroutines & Flow", role = "Asynchronous event stream architecture")
                    CreditRow(name = "Coil", role = "Asynchronous artwork decoding and caching")
                    CreditRow(name = "OkHttp & Jsoup", role = "Network protocol client and parsing")
                }
            }

            // Providers — canonical user-facing home for service transparency
            // (Settings no longer carries a standalone Providers section).
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(ArcluneTheme.cornerRadius.medium),
                colors = CardDefaults.cardColors(
                    containerColor = ArcluneTheme.colors.secondaryBg.copy(alpha = 0.7f)
                ),
                border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.6f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(ArcluneTheme.spacing.large)
                ) {
                    Text(
                        text = "Providers",
                        style = MaterialTheme.typography.titleMedium,
                        color = ArcluneTheme.colors.textPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
                    ProviderTransparency.services.forEach { service ->
                        CreditRow(
                            name = service.name,
                            role = service.capabilities
                        )
                    }
                }
            }

            // Legal / attribution — playful title, factual content.
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(ArcluneTheme.cornerRadius.medium),
                colors = CardDefaults.cardColors(
                    containerColor = ArcluneTheme.colors.secondaryBg.copy(alpha = 0.7f)
                ),
                border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.6f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(ArcluneTheme.spacing.large)
                ) {
                    Text(
                        text = ProviderTransparency.LEGAL_TITLE,
                        style = MaterialTheme.typography.titleMedium,
                        color = ArcluneTheme.colors.textPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
                    ProviderTransparency.legalParagraphs.forEach { paragraph ->
                        Text(
                            text = paragraph,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ArcluneTheme.colors.textSecondary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    // Playful creator credit — part of the existing legal section,
                    // not a standalone disclaimer.
                    Text(
                        text = "More Please \"Dont Sue Me\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textPrimary,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Contact me at:",
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.textMuted
                    )
                    Text(
                        text = "shamshir_ke_abba",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.accent,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Discord",
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.textMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun CreditRow(
    name: String,
    role: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            color = ArcluneTheme.colors.textPrimary,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = role,
            style = MaterialTheme.typography.labelSmall,
            color = ArcluneTheme.colors.textMuted
        )
    }
}
