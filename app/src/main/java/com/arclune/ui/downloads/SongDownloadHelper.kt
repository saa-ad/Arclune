package com.arclune.ui.downloads

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadUnavailableException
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
data class SongDownloadResult(
    val started: Boolean,
    val errorMessage: String? = null,
    val infoMessage: String? = null
)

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
    suspend fun download(song: Song): Boolean = downloadWithResult(song).started

    suspend fun downloadWithResult(song: Song): SongDownloadResult {
        val item: DiscoveryItem = song.toDownloadDiscoveryItem()
            ?: return SongDownloadResult(false, "This track cannot be downloaded.")
        return downloadDiscoveryItemWithResult(item)
    }

    /**
     * Starts (or retries) a download directly from a rich [DiscoveryItem],
     * preserving all canonical provider identity and catalogue metadata in [DiscoveryItem.extra].
     */
    suspend fun downloadDiscoveryItem(item: DiscoveryItem): Boolean =
        downloadDiscoveryItemWithResult(item).started

    suspend fun downloadDiscoveryItemWithResult(item: DiscoveryItem): SongDownloadResult {
        return try {
            enqueueDownloadUseCase(item)
            SongDownloadResult(started = true)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: DownloadUnavailableException) {
            SongDownloadResult(
                started = false,
                errorMessage = e.userMessage
            )
        } catch (_: IllegalArgumentException) {
            SongDownloadResult(
                started = false,
                errorMessage = "This track is not currently available for offline download."
            )
        } catch (_: Exception) {
            SongDownloadResult(
                started = false,
                errorMessage = "Unable to start download. Please try again."
            )
        }
    }
}
