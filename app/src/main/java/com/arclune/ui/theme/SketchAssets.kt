package com.arclune.ui.theme

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arclune.R

// ----------------------------------------------------------------------
// Approved Sketch raster assets (Sketch theme ONLY).
//
// These composables layer the real handcrafted PNGs from
// res/drawable-nodpi with live Compose content. Dynamic text, artwork,
// buttons, and controls always stay real Compose UI; the PNGs supply only
// the physical paper surfaces and decorative elements.
//
// Performance: painters come from painterResource (Compose caches them
// across recompositions — no repeated decode, no per-frame allocation).
// Aspect ratios are enforced via aspectRatio so artwork is never
// stretched; decorative Images are contentDescription-free.
// ----------------------------------------------------------------------

/**
 * Full-Player hero: dynamic album artwork seen THROUGH the torn opening of
 * sketch_player_torn_paper. The artwork window ([PLAYER_ARTWORK_FRACTION])
 * is deliberately larger than the transparent hole so the torn lip, graphite
 * hatching, and paper fibers overlap the print like a real mount.
 */
@Composable
fun SketchPlayerHeroFrame(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier = modifier.aspectRatio(1f)) {
        Box(
            modifier = Modifier
                .fillMaxSize(SketchAssetGeometry.PLAYER_ARTWORK_FRACTION)
                .align(Alignment.Center),
            content = content
        )
        Image(
            painter = painterResource(R.drawable.sketch_player_torn_paper),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit
        )
    }
}

/**
 * Discover / playlist-detail hero: dynamic artwork seen THROUGH the torn
 * opening of sketch_album_torn_frame. Same mounted-print language as the
 * player hero, at the smaller editorial scale.
 */
@Composable
fun SketchAlbumHeroFrame(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier = modifier.aspectRatio(1f)) {
        Box(
            modifier = Modifier
                .fillMaxSize(SketchAssetGeometry.ALBUM_ARTWORK_FRACTION)
                .align(Alignment.Center),
            content = content
        )
        Image(
            painter = painterResource(R.drawable.sketch_album_torn_frame),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit
        )
    }
}

/**
 * Playlist paper mount: sketch_playlist_mount is the visual SURFACE behind
 * the dynamic album collage (custom cover wins inside [coverContent] via
 * PlaylistCoverArt). A hand-drawn paperclip visibly pins the composition;
 * title/metadata/actions stay real Compose UI below the mount.
 */
@Composable
fun SketchPlaylistMount(
    coverContent: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        Image(
            painter = painterResource(R.drawable.sketch_playlist_mount),
            contentDescription = null,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2048f / 1117f),
            contentScale = ContentScale.Fit
        )
        // Square collage/print centered on the mount with paper margins.
        // Mount height is ~0.545 of its width, so 0.46 leaves breathing room.
        Box(
            modifier = Modifier
                .fillMaxWidth(0.46f)
                .aspectRatio(1f)
                .align(Alignment.Center),
            content = coverContent
        )
        // Paperclip sits ON the composition (above mount + collage), pinning
        // the visible paper edge. The raster carries wide transparent margins
        // around the drawn clip, so the box is sized up and dropped slightly
        // to land the graphite clip itself across the paper's top edge.
        Image(
            painter = painterResource(R.drawable.sketch_paperclip),
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = 8.dp)
                .size(width = 96.dp, height = 54.dp),
            contentScale = ContentScale.Fit
        )
    }
}

/**
 * Paper card/button surface from sketch_paper_card. Dynamic text/icons stay
 * Compose UI layered over the card. Fixed aspect preserves the card's
 * drawn proportions on narrow and normal phone layouts.
 */
@Composable
fun SketchPaperCard(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.aspectRatio(1375f / 768f)
    ) {
        Image(
            painter = painterResource(R.drawable.sketch_paper_card),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.FillBounds
        )
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}

/** Subtle collage tape from sketch_tape. Intentional accents only. */
@Composable
fun SketchTapeStrip(
    modifier: Modifier = Modifier,
    width: Dp = 88.dp,
    angleDeg: Float = -4f
) {
    Image(
        painter = painterResource(R.drawable.sketch_tape),
        contentDescription = null,
        modifier = modifier
            .graphicsLayer { rotationZ = angleDeg }
            .size(width = width, height = width * 768f / 1375f),
        contentScale = ContentScale.Fit
    )
}

/**
 * Graphite section divider from sketch_graphite_divider. Cropped (never
 * stretched) to a fixed height so the hand-drawn stroke keeps its weight.
 */
@Composable
fun SketchGraphiteDivider(
    modifier: Modifier = Modifier
) {
    Image(
        painter = painterResource(R.drawable.sketch_graphite_divider),
        contentDescription = null,
        modifier = modifier
            .fillMaxWidth()
            .height(12.dp),
        contentScale = ContentScale.Crop
    )
}

/**
 * Pencil active-line accent from sketch_pencil_underline. Cropped (never
 * stretched); the caller controls width/alignment. Visual only — lyric
 * sync, timing, and auto-scroll are untouched.
 */
@Composable
fun SketchPencilUnderline(
    modifier: Modifier = Modifier,
    widthFraction: Float = 0.72f
) {
    Image(
        painter = painterResource(R.drawable.sketch_pencil_underline),
        contentDescription = null,
        modifier = modifier
            .fillMaxWidth(widthFraction)
            .height(10.dp),
        contentScale = ContentScale.Crop
    )
}
