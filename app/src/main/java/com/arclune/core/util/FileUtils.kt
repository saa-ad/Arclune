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
        return ext in setOf("mp3", "flac", "wav", "m4a", "aac", "ogg", "opus")
    }

    fun isLyricsFile(filename: String): Boolean {
        return getExtension(filename) == "lrc"
    }

    fun exists(path: String): Boolean {
        return File(path).exists()
    }
}
