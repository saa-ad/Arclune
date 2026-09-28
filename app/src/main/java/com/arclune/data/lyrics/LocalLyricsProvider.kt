package com.arclune.data.lyrics

import com.arclune.domain.model.LyricsState
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Dual-format local sidecar resolver implementing strict precedence:
 * 1. Checks if "$basePath.json" exists and parses via [JsonLyricsParser]. If valid, returns Synced.
 * 2. Checks if "$basePath.lrc" exists and parses via [EnhancedLrcParser]. If valid, returns Synced.
 * 3. If neither exists or both fail validation, emits [LyricsState.NotFound].
 */
@Singleton
class LocalLyricsProvider @Inject constructor(
    private val jsonLyricsParser: JsonLyricsParser,
    private val enhancedLrcParser: EnhancedLrcParser
) {

    fun resolveLyrics(basePath: String): LyricsState {
        val cleanBasePath = if (basePath.contains(".")) basePath.substringBeforeLast(".") else basePath

        // 1. Check if "$basePath.json" exists
        val jsonFile = File("$cleanBasePath.json").takeIf { it.exists() && it.isFile }
            ?: File("$basePath.json").takeIf { it.exists() && it.isFile }

        if (jsonFile != null) {
            val jsonContent = try {
                jsonFile.readText()
            } catch (_: Exception) {
                null
            }
            val lines = jsonLyricsParser.parse(jsonContent)
            if (lines.isNotEmpty()) {
                return LyricsState.Synced(lines)
            }
        }

        // 2. Check if "$basePath.lrc" exists
        val lrcFile = File("$cleanBasePath.lrc").takeIf { it.exists() && it.isFile }
            ?: File("$basePath.lrc").takeIf { it.exists() && it.isFile }

        if (lrcFile != null) {
            val lrcContent = try {
                lrcFile.readText()
            } catch (_: Exception) {
                null
            }
            val lines = enhancedLrcParser.parse(lrcContent)
            if (lines.isNotEmpty()) {
                return LyricsState.Synced(lines)
            }
        }

        // 3. Neither exists or both failed validation
        return LyricsState.NotFound
    }

    fun resolveLyrics(audioFile: File): LyricsState {
        return resolveLyrics(audioFile.absolutePath)
    }
}
