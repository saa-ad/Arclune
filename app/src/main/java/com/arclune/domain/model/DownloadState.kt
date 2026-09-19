package com.arclune.domain.model

import android.net.Uri

sealed interface DownloadState {
    data class Queued(val id: String) : DownloadState
    data class Downloading(
        val id: String,
        val progress: Float,
        val bytesDownloaded: Long,
        val totalBytes: Long
    ) : DownloadState
    data class Paused(val id: String, val progress: Float) : DownloadState
    data class Completed(val id: String, val localUri: Uri) : DownloadState
    data class Failed(val id: String, val error: String) : DownloadState
}
