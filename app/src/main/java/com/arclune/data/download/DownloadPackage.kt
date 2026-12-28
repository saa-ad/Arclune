package com.arclune.data.download

import com.google.gson.Gson
import java.io.File

/**
 * Lightweight sidecar metadata recording which authorized provider actually supplied
 * the downloaded audio when it differs from the canonical requested song identity.
 * Stored inside the song's package directory so no Room schema migration is required.
 */
data class DownloadSourceMetadata(
    val requestedProvider: String,
    val requestedItemId: String,
    val sourceProvider: String,
    val sourceTrackId: String,
    val confidence: Double? = null,
    val isrcMatched: Boolean = false,
    val fallbackUsed: Boolean = false
)

/**
 * Represents a self-contained local song package directory for downloaded music.
 *
 * Each downloaded song is stored in its own isolated folder:
 * downloads/
 * └── <song package>/
 *       ├── <audio-file>.<ext>
 *       ├── <audio-file>.lrc          [optional]
 *       ├── <audio-file>.json         [optional]
 *       └── <audio-file>.source.json  [optional: fallback provenance]
 *
 * Sidecar filenames are strictly derived from the base name of the downloaded audio file,
 * making local playback and lyrics discovery provider-agnostic.
 */
data class DownloadPackage(
    val packageDir: File,
    val audioFile: File,
    val lrcFile: File,
    val jsonFile: File,
    val sourceMetaFile: File = File(audioFile.parentFile ?: audioFile, "${audioFile.nameWithoutExtension}.source.json")
) {
    val exists: Boolean get() = audioFile.exists() && audioFile.isFile

    companion object {
        private val gson = Gson()

        /**
         * Resolves a [DownloadPackage] given an existing or destination audio file.
         */
        fun fromAudioFile(audioFile: File): DownloadPackage {
            val dir = audioFile.parentFile ?: audioFile
            val baseName = audioFile.nameWithoutExtension
            return DownloadPackage(
                packageDir = dir,
                audioFile = audioFile,
                lrcFile = File(dir, "$baseName.lrc"),
                jsonFile = File(dir, "$baseName.json"),
                sourceMetaFile = File(dir, "$baseName.source.json")
            )
        }

        /**
         * Constructs a [DownloadPackage] given the root downloads directory,
         * a package folder name, and an audio filename.
         */
        fun create(
            downloadsDir: File,
            packageDirName: String,
            audioFileName: String
        ): DownloadPackage {
            val dir = File(downloadsDir, packageDirName)
            val audioFile = File(dir, audioFileName)
            val baseName = audioFile.nameWithoutExtension
            return DownloadPackage(
                packageDir = dir,
                audioFile = audioFile,
                lrcFile = File(dir, "$baseName.lrc"),
                jsonFile = File(dir, "$baseName.json"),
                sourceMetaFile = File(dir, "$baseName.source.json")
            )
        }

        /**
         * Writes [metadata] atomically to [file] using a temporary sibling file.
         */
        fun writeSourceMetadata(file: File, metadata: DownloadSourceMetadata): Boolean {
            return try {
                file.parentFile?.mkdirs()
                val temp = File("${file.absolutePath}.tmp")
                temp.writeText(gson.toJson(metadata), Charsets.UTF_8)
                if (temp.exists() && temp.length() > 0L) {
                    if (file.exists()) file.delete()
                    temp.renameTo(file)
                } else {
                    temp.delete()
                    false
                }
            } catch (_: Exception) {
                false
            }
        }

        /**
         * Reads optional [DownloadSourceMetadata] from [file], returning null if absent or invalid.
         */
        fun readSourceMetadata(file: File): DownloadSourceMetadata? {
            if (!file.exists() || !file.isFile || file.length() <= 0L) return null
            return try {
                val parsed = gson.fromJson(file.readText(Charsets.UTF_8), DownloadSourceMetadata::class.java)
                if (parsed != null && !parsed.sourceProvider.isNullOrBlank() && !parsed.sourceTrackId.isNullOrBlank()) {
                    parsed
                } else {
                    null
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}
