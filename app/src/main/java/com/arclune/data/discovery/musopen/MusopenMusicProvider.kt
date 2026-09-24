package com.arclune.data.discovery.musopen

import com.arclune.core.common.Result
import com.arclune.data.discovery.archiveorg.AbstractArchiveOrgMusicProvider
import com.arclune.data.discovery.archiveorg.ArchiveOrgApiService
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Musopen catalog (classical music, public-domain recordings).
 *
 * Musopen no longer exposes a public API (their api.musopen.org service was retired
 * and the current site serves a client-side app with paid downloads). The only
 * legitimate, documented public access to Musopen content is the curated Musopen
 * collection on the Internet Archive (`collection:musopen`), which this provider
 * surfaces with the distinct `musopen` identity.
 */
@Singleton
class MusopenMusicProvider @Inject constructor(
    api: ArchiveOrgApiService
) : AbstractArchiveOrgMusicProvider(
    api = api,
    providerId = "musopen",
    providerName = "Musopen",
    collectionFilter = "musopen"
), MusicProvider {

    // Capabilities behave identically to the Internet Archive provider
    // (lazy metadata resolution against the collection's items).

    override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability =
        super.getPlaybackCapability(track)

    override suspend fun getDownloadCapability(track: ProviderTrack): DownloadCapability =
        super.getDownloadCapability(track)

    override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> =
        super.getStreamUrl(track)

    override suspend fun getDownloadInfo(track: ProviderTrack): Result<DownloadInfo?> =
        super.getDownloadInfo(track)
}