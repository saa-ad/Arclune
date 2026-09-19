package com.arclune.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import com.arclune.domain.model.Artist
import com.arclune.ui.theme.ArcluneTheme

@Composable
fun ArtistItemRow(
    artist: Artist,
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
        Box(
            modifier = Modifier
                .size(ArcluneTheme.dimensions.artworkThumbnailSmall)
                .clip(CircleShape)
                .background(ArcluneTheme.colors.secondaryBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Person,
                contentDescription = null,
                tint = ArcluneTheme.colors.accent,
                modifier = Modifier.size(ArcluneTheme.dimensions.iconSmall)
            )
        }

        Spacer(modifier = Modifier.width(ArcluneTheme.spacing.medium))

        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = artist.name,
                style = MaterialTheme.typography.titleMedium,
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            val tracksText = if (artist.songCount == 1) "1 track" else "${artist.songCount} tracks"
            val albumsText = if (artist.albumCount == 1) "1 album" else "${artist.albumCount} albums"

            Text(
                text = "$tracksText • $albumsText",
                style = MaterialTheme.typography.bodyMedium,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
