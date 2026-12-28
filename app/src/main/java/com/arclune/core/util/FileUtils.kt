package com.arclune.core.util

import java.io.File

object FileUtils {

    fun getExtension(pathOrName: String): String {
        val lastDot = pathOrName.lastIndexOf('.')
        return if (lastDot != -1 && lastDot < pathOrName.length - 1) {
            pathOrName.substring(lastDot + 1).lowercase()
        } else {
            ""
        }
    }

    fun isAudioFile(filename: String): Boolean {
        val ext = getExtension(filename)
        return ext in setOf("mp3", "flac", "wav", "m4a", "aac", "ogg", "opus", "webm")
    }

    fun isLyricsFile(filename: String): Boolean {
        return getExtension(filename) == "lrc"
    }

    fun exists(path: String): Boolean {
        return File(path).exists()
    }

    /**
     * Safely resolves a local filesystem path or URI string (e.g. "file:///data/user/0/...")
     * to a [File], using Android's [Uri] parsing semantics rather than naive String path handling.
     * Returns null if the path/URI is blank or cannot be resolved to a local file.
     */
    fun resolveToFile(pathOrUri: String?): File? {
        if (pathOrUri.isNullOrBlank()) return null
        return try {
            val uri = android.net.Uri.parse(pathOrUri)
            val path = when (uri.scheme) {
                "file" -> uri.path
                null -> pathOrUri
                else -> null
            }
            path?.takeIf { it.isNotBlank() }?.let { File(it) }
        } catch (_: Exception) {
            null
        }
    }
}
