package com.arclune.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.arclune.domain.model.Album
import com.arclune.ui.theme.ArcluneTheme

@Composable
fun AlbumItemRow(
    album: Album,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(
                horizontal = ArcluneTheme.spacing.medium,
                vertical = ArcluneTheme.spacing.small
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArcluneArtwork(
            artworkUri = album.artworkUri,
            contentDescription = "${album.title} artwork",
            modifier = Modifier.size(ArcluneTheme.dimensions.artworkThumbnailMedium)
        )

        Spacer(modifier = Modifier.width(ArcluneTheme.spacing.medium))

        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = album.title,
                style = MaterialTheme.typography.titleMedium,
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = album.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(ArcluneTheme.spacing.small))

        val countText = if (album.songCount == 1) "1 track" else "${album.songCount} tracks"
        Text(
            text = countText,
            style = MaterialTheme.typography.labelSmall,
            color = ArcluneTheme.colors.textMuted
        )
    }
}
