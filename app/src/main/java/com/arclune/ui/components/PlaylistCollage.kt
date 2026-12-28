package com.arclune.ui.components

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.arclune.domain.model.Song
import com.arclune.ui.theme.ArcluneTheme
import java.io.File

/**
 * Default playlist artwork derived from contents.
 *
 * A playlist WITHOUT a user-selected custom cover ([coverPath]) automatically
 * shows up to the first 4 DISTINCT album artworks of its tracks, in playlist
 * order, as a gapless 2×2 collage. Generated artwork never overwrites a
 * custom cover: [coverPath] (non-null + file exists) always wins.
 *
 * Layout by usable cover count:
 * - 1: dominant full-bleed artwork
 * - 2: balanced two-panel split
 * - 3: two on top, third full-width below
 * - 4+: 2×2 grid of the first four
 * - 0: [fallback] (existing default behavior)
 */
fun selectPlaylistCollageArtworks(songs: List<Song>, limit: Int = 4): List<Uri> {
    if (songs.isEmpty() || limit <= 0) return emptyList()
    val seen = LinkedHashSet<String>()
    val out = ArrayList<Uri>(minOf(limit, 4))
    for (song in songs) {
        val artwork = song.artworkUri ?: continue
        if (seen.add(artwork.toString())) {
            out.add(artwork)
            if (out.size >= limit) break
        }
    }
    return out
}

@Composable
fun PlaylistCoverArt(
    coverPath: String?,
    collageArtworks: List<Uri>,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit
) {
    // Main-thread file stat runs once per path, not on every recomposition.
    val customCover: Any? = remember(coverPath) {
        if (!coverPath.isNullOrBlank()) {
            if (coverPath.startsWith("http://") || coverPath.startsWith("https://") || coverPath.startsWith("content://")) {
                coverPath
            } else {
                val file = File(coverPath)
                if (file.exists()) file else null
            }
        } else {
            null
        }
    }
    // Normalize list identity so equal emissions don't re-trigger image loads.
    val covers = remember(collageArtworks) { collageArtworks.toList() }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        when {
            customCover != null -> {
                CollageCell(
                    model = customCover,
                    contentDescription = contentDescription,
                    modifier = Modifier.fillMaxSize()
                )
            }
            covers.isNotEmpty() -> {
                PlaylistCollage(
                    artworks = covers,
                    contentDescription = contentDescription,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> fallback()
        }
    }
}

@Composable
private fun PlaylistCollage(
    artworks: List<Uri>,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    when (minOf(artworks.size, 4)) {
        1 -> {
            CollageCell(
                model = artworks[0],
                contentDescription = contentDescription,
                modifier = modifier
            )
        }
        2 -> {
            Row(modifier = modifier) {
                CollageCell(
                    model = artworks[0],
                    contentDescription = contentDescription,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                CollageCell(
                    model = artworks[1],
                    contentDescription = contentDescription,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        }
        3 -> {
            Column(modifier = modifier) {
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    CollageCell(
                        model = artworks[0],
                        contentDescription = contentDescription,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    CollageCell(
                        model = artworks[1],
                        contentDescription = contentDescription,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                CollageCell(
                    model = artworks[2],
                    contentDescription = contentDescription,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
        }
        else -> {
            Column(modifier = modifier) {
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    CollageCell(
                        model = artworks[0],
                        contentDescription = contentDescription,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    CollageCell(
                        model = artworks[1],
                        contentDescription = contentDescription,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    CollageCell(
                        model = artworks[2],
                        contentDescription = contentDescription,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    CollageCell(
                        model = artworks[3],
                        contentDescription = contentDescription,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }
        }
    }
}

@Composable
private fun CollageCell(
    model: Any,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val context = LocalContext.current
    val request = remember(model, isReducedMotion) {
        val modelUri = model as? Uri
        ImageRequest.Builder(context)
            .data(model)
            .size(ARTWORK_THUMBNAIL_SIZE_PX)
            .apply {
                if (modelUri != null) {
                    memoryCacheKey(artworkMemoryCacheKey(modelUri, ARTWORK_THUMBNAIL_SIZE_PX))
                }
            }
            .crossfade(if (isReducedMotion) 0 else 150)
            .build()
    }
    SubcomposeAsyncImage(
        model = request,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier,
        // Failed cells stay transparent over the container background:
        // never a broken-image glyph inside the collage.
        error = { Box(modifier = Modifier.fillMaxSize()) }
    )
}
