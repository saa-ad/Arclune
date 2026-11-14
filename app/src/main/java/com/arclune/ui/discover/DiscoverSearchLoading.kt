package com.arclune.ui.discover

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.arclune.ui.theme.ArcluneTheme

/**
 * Short, casual contextual messages shown under the search progress visual.
 *
 * The message is chosen once by [DiscoverViewModel] when a search starts and
 * held stable in UI state for that search — it never changes per frame or
 * per recomposition. No fake progress percentages: the equalizer below
 * communicates activity only.
 */
object SearchLoadingMessages {
    val MESSAGES = listOf(
        "Finding something good…",
        "Digging through the music…",
        "Looking for a vibe…",
        "One second — tuning things up…",
        "Chasing that melody…",
        "Cueing the good stuff…"
    )

    fun pick(random: kotlin.random.Random = kotlin.random.Random): String =
        MESSAGES.random(random)
}

/**
 * Arclune-specific search progress state: a restrained equalizer motion in
 * the theme accent over the shared atmospheric background, plus the
 * contextual message for the current search.
 *
 * - No generic circular indicator, no giant wheel, no percentages.
 * - The infinite transition lives only in this branch: it is created when
 *   the search starts and disposed when results arrive, so search state
 *   changes never drive continuous recomposition elsewhere.
 * - Reduced motion: static bars + message, no continuous animation.
 */
@Composable
fun DiscoverSearchLoading(
    message: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.semantics { contentDescription = "Searching" },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        SearchEqualizer()
        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = ArcluneTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }
}

@Composable
private fun SearchEqualizer(
    modifier: Modifier = Modifier
) {
    val barCount = 7
    // Static rhythm used for reduced motion (also the rest pose).
    val restFractions = listOf(0.35f, 0.6f, 0.45f, 0.85f, 0.55f, 0.7f, 0.4f)

    Row(
        modifier = modifier.height(40.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        if (ArcluneTheme.isReducedMotion) {
            restFractions.forEachIndexed { index, fraction ->
                EqualizerBar(
                    fraction = fraction,
                    highlighted = index == barCount / 2
                )
            }
        } else {
            val transition = rememberInfiniteTransition(label = "search-equalizer")
            repeat(barCount) { index ->
                val rest = restFractions[index]
                val animated by transition.animateFloat(
                    initialValue = rest * 0.45f,
                    targetValue = rest,
                    animationSpec = infiniteRepeatable(
                        animation = tween(
                            durationMillis = 620 + index * 85,
                            easing = FastOutSlowInEasing
                        ),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "search-bar-$index"
                )
                EqualizerBar(
                    fraction = animated,
                    highlighted = index == barCount / 2
                )
            }
        }
    }
}

@Composable
private fun EqualizerBar(
    fraction: Float,
    highlighted: Boolean
) {
    Box(
        modifier = Modifier
            .width(5.dp)
            .fillMaxHeight(fraction.coerceIn(0.08f, 1f))
            .clip(RoundedCornerShape(3.dp))
            .background(
                if (highlighted) ArcluneTheme.colors.accent
                else ArcluneTheme.colors.accent.copy(alpha = 0.55f)
            )
    )
}
