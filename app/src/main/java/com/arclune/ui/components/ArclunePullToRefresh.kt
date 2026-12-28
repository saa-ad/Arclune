package com.arclune.ui.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.arclune.ui.theme.ArcluneTheme

/**
 * Reusable ARCLUNE-styled pull-to-refresh wrapper built on Material3 [PullToRefreshBox].
 * Zero extra dependencies; matches the locked Crimson palette and low-overhead rendering.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArclunePullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit
) {
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = state,
        modifier = modifier,
        contentAlignment = contentAlignment,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = state,
                isRefreshing = isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter),
                containerColor = ArcluneTheme.colors.elevatedSurface,
                color = ArcluneTheme.colors.accent
            )
        },
        content = content
    )
}
