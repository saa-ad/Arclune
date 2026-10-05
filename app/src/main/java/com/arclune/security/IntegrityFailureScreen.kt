package com.arclune.security

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Minimal, controlled failure screen displayed when the installed APK fails
 * runtime certificate integrity verification.
 *
 * Prevents access to any player, network, or data components while avoiding
 * unhandled crashes or internal information disclosure.
 */
@Composable
fun IntegrityFailureScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F0E13))
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "This copy of Arclune failed integrity verification.",
            color = Color(0xFFF0F0F0),
            fontSize = 16.sp,
            textAlign = TextAlign.Center
        )
    }
}
