/*
 * Copyright (C) 2026 Arclune Contributors
 * Adapted from BeatWave v6.1.1 (https://github.com/vortexapps67/BeatWave) & ViMusic / vivi-music.
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package com.arclune.data.discovery.ytm

internal data class YtmTrackItem(
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val artworkUrl: String? = null,
    val durationMs: Long = 0L,
    val albumBrowseId: String? = null,
    val artistBrowseId: String? = null,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val year: Int = 0,
    val isExplicit: Boolean = false
)

internal data class YtmAlbumItem(
    val browseId: String,
    val playlistId: String? = null,
    val title: String,
    val artist: String,
    val artistBrowseId: String? = null,
    val artworkUrl: String? = null,
    val year: Int = 0,
    val collectionType: String? = "Album"
)

internal data class YtmAlbumDetail(
    val album: YtmAlbumItem,
    val tracks: List<YtmTrackItem>,
    val continuationToken: String? = null
)

internal data class YtmArtistItem(
    val browseId: String,
    val name: String,
    val artworkUrl: String? = null,
    val subscriberCountText: String? = null
)

internal data class YtmArtistDetail(
    val artist: YtmArtistItem,
    val bio: String? = null,
    val topTracks: List<YtmTrackItem> = emptyList(),
    val albums: List<YtmAlbumItem> = emptyList(),
    val singles: List<YtmAlbumItem> = emptyList(),
    val allSongsBrowseId: String? = null,
    val allSongsParams: String? = null
)

internal data class YtmPage<T>(
    val items: List<T>,
    val continuationToken: String? = null
)

data class YtmResolvedStream(
    val videoId: String,
    val url: String,
    val mimeType: String,
    val bitrate: Int,
    val expiresAtMs: Long,
    val userAgent: String,
    val clientName: String = ""
)

internal data class InnerTubeClientProfile(
    val clientName: String,
    val clientVersion: String,
    val clientIdHeader: String,
    val userAgent: String,
    val osName: String? = null,
    val osVersion: String? = null,
    val deviceMake: String? = null,
    val deviceModel: String? = null,
    val androidSdkVersion: Int? = null,
    val isEmbedded: Boolean = false
)
