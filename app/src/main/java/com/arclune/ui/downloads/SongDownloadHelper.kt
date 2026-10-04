package com.arclune.ui.downloads

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongDownloadMenuState
import com.arclune.domain.model.songDownloadMenuState
import com.arclune.domain.model.toDownloadDiscoveryItem
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/**
 * Shared song-download wiring for song options menus (Search, Home, Library).
 *
 * Reuses the existing download system end to end: state is derived from the
 * canonical downloads flow (no duplicated state), and enqueue goes through
 * [EnqueueDownloadUseCase], which already dedups per provider identity and
 * retries failed/cancelled rows — a second tap can never start a duplicate
 * download. Streamed playback is untouched.
 */
class SongDownloadHelper @Inject constructor(
    private val observeDownloadsUseCase: ObserveDownloadsUseCase,
    private val enqueueDownloadUseCase: EnqueueDownloadUseCase
) {
    /** Canonical download records; owning ViewModels collect this reactively. */
    fun observeDownloads(): Flow<List<Download>> = observeDownloadsUseCase()

    /** Menu row state for [song] given the latest [downloads] snapshot. */
    fun menuState(song: Song, downloads: List<Download>): SongDownloadMenuState =
        songDownloadMenuState(song, downloads)

    /**
     * Starts (or retries) the download for [song]. Returns false when the song
     * has no provider identity or the item is not downloadable; the existing
     * pipeline resolves capability from the provider. Never throws.
     */
    suspend fun download(song: Song): Boolean {
        val item: DiscoveryItem = song.toDownloadDiscoveryItem() ?: return false
        return try {
            enqueueDownloadUseCase(item)
            true
        } catch (_: Exception) {
            false
        }
    }
}
