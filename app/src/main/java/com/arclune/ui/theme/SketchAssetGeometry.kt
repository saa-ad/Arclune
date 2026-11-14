package com.arclune.ui.theme

/**
 * Measured torn-opening geometry of the approved Sketch raster assets.
 *
 * Values are fractions of the full asset dimensions, measured from the
 * genuine alpha channel (alpha < 10 flood-filled from the image center):
 *
 * - sketch_player_torn_paper (2048x2048): hole x 0.261..0.728, y 0.229..0.758
 * - sketch_album_torn_frame (1254x1254):  hole x 0.223..0.806, y 0.221..0.794
 *
 * Pure data (no Compose/Android types) so the framing contract is
 * unit-testable. Both holes are near-centered, so Compose content is placed
 * in a centered square window sized to cover the hole plus a lip margin —
 * the torn lip then overlaps the artwork edges like a real mount.
 */
object SketchAssetGeometry {
    // sketch_player_torn_paper.png (MainPlayerTornPaper.png)
    const val PLAYER_HOLE_LEFT = 0.261f
    const val PLAYER_HOLE_RIGHT = 0.728f
    const val PLAYER_HOLE_TOP = 0.229f
    const val PLAYER_HOLE_BOTTOM = 0.758f

    // sketch_album_torn_frame.png (TornPaperAlbumFrame.png)
    const val ALBUM_HOLE_LEFT = 0.223f
    const val ALBUM_HOLE_RIGHT = 0.806f
    const val ALBUM_HOLE_TOP = 0.221f
    const val ALBUM_HOLE_BOTTOM = 0.794f

    /**
     * Centered square artwork window (fraction of frame size) placed BEHIND
     * each torn frame. Each window fully covers its hole with margin left
     * for the torn lip to overlap the artwork.
     */
    const val PLAYER_ARTWORK_FRACTION = 0.62f
    const val ALBUM_ARTWORK_FRACTION = 0.70f
}
