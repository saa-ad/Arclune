package com.arclune.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arclune.ui.theme.ArcluneTheme
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Semantic category for transient ARCLUNE feedback notifications.
 */
enum class ArcluneFeedbackKind {
    INFO,
    SUCCESS,
    BOOKMARK,
    ERROR
}

/**
 * Typed app-wide transient feedback message with optional tappable destination action.
 * Consumed by [ArcluneNavGraph]'s [ArcluneSnackbarHost] so every confirmation and error
 * shares ARCLUNE's visual identity and respects navigation state / Android Back.
 */
data class ArcluneFeedbackMessage(
    val message: String,
    val kind: ArcluneFeedbackKind = ArcluneFeedbackKind.INFO,
    val actionLabel: String? = null,
    val destinationRoute: String? = null,
    val duration: SnackbarDuration = SnackbarDuration.Short
)

/**
 * Process-local event bus for transient feedback confirmations from ViewModels
 * and screens (bookmarks, playlist adds, downloads, errors).
 */
object ArcluneFeedbackHub {
    private val _messages = MutableSharedFlow<ArcluneFeedbackMessage>(
        replay = 0,
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val messages: SharedFlow<ArcluneFeedbackMessage> = _messages.asSharedFlow()

    fun emit(message: ArcluneFeedbackMessage) {
        if (message.message.isBlank()) return
        _messages.tryEmit(message)
    }

    fun success(
        message: String,
        actionLabel: String? = null,
        destinationRoute: String? = null
    ) = emit(
        ArcluneFeedbackMessage(
            message = message,
            kind = ArcluneFeedbackKind.SUCCESS,
            actionLabel = actionLabel,
            destinationRoute = destinationRoute
        )
    )

    fun bookmark(
        message: String,
        actionLabel: String? = "View",
        destinationRoute: String? = null
    ) = emit(
        ArcluneFeedbackMessage(
            message = message,
            kind = ArcluneFeedbackKind.BOOKMARK,
            actionLabel = actionLabel,
            destinationRoute = destinationRoute
        )
    )

    fun info(
        message: String,
        actionLabel: String? = null,
        destinationRoute: String? = null
    ) = emit(
        ArcluneFeedbackMessage(
            message = message,
            kind = ArcluneFeedbackKind.INFO,
            actionLabel = actionLabel,
            destinationRoute = destinationRoute
        )
    )

    fun error(
        message: String,
        actionLabel: String? = null,
        destinationRoute: String? = null
    ) = emit(
        ArcluneFeedbackMessage(
            message = message,
            kind = ArcluneFeedbackKind.ERROR,
            actionLabel = actionLabel,
            destinationRoute = destinationRoute
        )
    )
}

/**
 * Maps internal throwables/messages into calm, user-readable strings without
 * leaking stack traces, HTTP internals, or class names.
 */
object UserFriendlyErrorFormatter {
    fun format(error: Throwable?, fallback: String): String {
        if (error == null) return fallback
        return when (error) {
            is UnknownHostException -> "No internet connection. Check your network and try again."
            is SocketTimeoutException -> "The request timed out. Please try again."
            is SecurityException -> "Permission is required to complete this action."
            is IOException -> fallback
            else -> sanitizeRawMessage(error.localizedMessage ?: error.message, fallback)
        }
    }

    fun sanitizeRawMessage(raw: String?, fallback: String): String {
        val text = raw?.trim().orEmpty()
        if (text.isBlank()) return fallback
        val looksTechnical = text.contains("Exception") ||
            text.contains("java.") ||
            text.contains("kotlin.") ||
            text.contains("android.") ||
            text.contains("SQLite") ||
            text.contains("HTTP ") ||
            text.contains("Unable to resolve host") ||
            text.contains("Failed to connect") ||
            text.contains("unexpected end of stream") ||
            text.length > 140
        return if (looksTechnical) fallback else text
    }
}

/**
 * ARCLUNE-themed SnackbarHost used everywhere instead of default Material 3 snackbars.
 * Supports whole-banner tap when an action/destination is attached, restrained motion,
 * TalkBack live-region announcements, and high-contrast Crimson surface styling.
 */
@Composable
fun ArcluneSnackbarHost(
    hostState: SnackbarHostState,
    kind: ArcluneFeedbackKind = ArcluneFeedbackKind.INFO,
    onBodyClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    SnackbarHost(
        hostState = hostState,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) { data ->
        AnimatedVisibility(
            visible = true,
            enter = if (isReducedMotion) {
                fadeIn(tween(0))
            } else {
                fadeIn(tween(160)) + slideInVertically(tween(180)) { it / 3 }
            },
            exit = if (isReducedMotion) {
                fadeOut(tween(0))
            } else {
                fadeOut(tween(120)) + slideOutVertically(tween(140)) { it / 4 }
            }
        ) {
            ArcluneSnackbarCard(
                data = data,
                kind = kind,
                onBodyClick = onBodyClick
            )
        }
    }
}

@Composable
private fun ArcluneSnackbarCard(
    data: SnackbarData,
    kind: ArcluneFeedbackKind,
    onBodyClick: (() -> Unit)?
) {
    val colors = ArcluneTheme.colors
    val accentTint: Color
    val icon: ImageVector
    when (kind) {
        ArcluneFeedbackKind.SUCCESS -> {
            accentTint = colors.success
            icon = Icons.Outlined.CheckCircle
        }
        ArcluneFeedbackKind.BOOKMARK -> {
            accentTint = colors.accent
            icon = Icons.Outlined.BookmarkAdded
        }
        ArcluneFeedbackKind.ERROR -> {
            accentTint = colors.error
            icon = Icons.Outlined.ErrorOutline
        }
        ArcluneFeedbackKind.INFO -> {
            accentTint = colors.accent
            icon = Icons.Outlined.Info
        }
    }
    val actionLabel = data.visuals.actionLabel
    val isTappable = onBodyClick != null || actionLabel != null

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.cardSurface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, accentTint.copy(alpha = if (kind == ArcluneFeedbackKind.ERROR) 0.52f else 0.36f)),
        shadowElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .then(
                if (isTappable) {
                    Modifier.clickable(
                        role = Role.Button,
                        onClick = {
                            if (actionLabel != null) {
                                data.performAction()
                            } else {
                                onBodyClick?.invoke()
                                data.dismiss()
                            }
                        }
                    )
                } else {
                    Modifier
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(accentTint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentTint,
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = data.visuals.message,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (actionLabel != null) {
                Spacer(modifier = Modifier.width(10.dp))
                Surface(
                    onClick = { data.performAction() },
                    shape = RoundedCornerShape(8.dp),
                    color = accentTint.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, accentTint.copy(alpha = 0.38f)),
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 36.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = accentTint,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

suspend fun SnackbarHostState.showArcluneFeedback(
    message: ArcluneFeedbackMessage,
    onAction: ((String) -> Unit)? = null
): SnackbarResult {
    currentSnackbarData?.dismiss()
    val result = showSnackbar(
        message = message.message,
        actionLabel = message.actionLabel,
        withDismissAction = false,
        duration = message.duration
    )
    if (result == SnackbarResult.ActionPerformed && !message.destinationRoute.isNullOrBlank()) {
        onAction?.invoke(message.destinationRoute)
    }
    return result
}
