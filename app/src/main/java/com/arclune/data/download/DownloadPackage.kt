package com.arclune.data.download

import java.io.File

/**
 * Represents a self-contained local song package directory for downloaded music.
 *
 * Each downloaded song is stored in its own isolated folder:
 * downloads/
 * └── <song package>/
 *       ├── <audio-file>.<ext>
 *       ├── <audio-file>.lrc   [optional]
 *       └── <audio-file>.json  [optional]
 *
 * Sidecar filenames are strictly derived from the base name of the downloaded audio file,
 * making local playback and lyrics discovery provider-agnostic.
 */
data class DownloadPackage(
    val packageDir: File,
    val audioFile: File,
    val lrcFile: File,
    val jsonFile: File
) {
    val exists: Boolean get() = audioFile.exists() && audioFile.isFile

    companion object {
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
                jsonFile = File(dir, "$baseName.json")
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
                jsonFile = File(dir, "$baseName.json")
            )
        }
    }
}
