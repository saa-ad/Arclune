package com.arclune.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.security.MessageDigest

/**
 * Cached lyrics entity stored in Room to prevent repeated network calls across app restarts.
 * Keyed by [providerTrackId], which stores either a native provider track ID or a
 * deterministic MD5 hash of "${artist.lowercase()}_${title.lowercase()}" for local media.
 */
@Entity(
    tableName = "lyrics",
    indices = [
        Index(value = ["providerTrackId"], unique = true)
    ]
)
data class LyricsEntity(
    @PrimaryKey
    val providerTrackId: String,
    val lyricsType: String, // "SYNCED", "PLAIN", "UNAVAILABLE", "UNKNOWN"
    val plainText: String? = null,
    val syncedLyricsJson: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
    val offsetMs: Long = 0L
) {
    val lyricsContent: String?
        get() = syncedLyricsJson ?: plainText

    companion object {
        /**
         * Resolves the deterministic cache primary key. If [trackId] is a native provider ID
         * (non-blank and not a local uri/identifier), it is used directly. Otherwise, generates
         * an MD5 hash of "${artist.lowercase()}_${title.lowercase()}".
         */
        fun getDeterministicId(trackId: String?, title: String, artist: String): String {
            val trimmedId = trackId?.trim().orEmpty()
            if (trimmedId.isNotEmpty() && !trimmedId.startsWith("content://") && !trimmedId.startsWith("file://")) {
                return trimmedId
            }
            return generateMd5Key(artist, title)
        }

        /**
         * Generates a deterministic MD5 hash of "${artist.lowercase()}_${title.lowercase()}".
         */
        fun generateMd5Key(artist: String, title: String): String {
            val key = "${artist.lowercase().trim()}_${title.lowercase().trim()}"
            val md = MessageDigest.getInstance("MD5")
            val digest = md.digest(key.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
