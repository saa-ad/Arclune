package com.arclune.data.lyrics

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Resolves bundled or curated canonical lyrics artifacts (LRC and JSON word sync)
 * packaged with the application (in assets/lyrics/) or available in development directories.
 *
 * Used by providers (such as JioSaavn) and download capability resolvers to attach
 * canonical lyrics metadata when preparing track packages for download.
 */
@Singleton
class BundledLyricsResolver @Inject constructor(
    @ApplicationContext private val context: Context
) {

    data class LyricsArtifacts(
        val lrcContent: String? = null,
        val jsonContent: String? = null
    )

    /**
     * Resolves bundled lyrics for the given [title] and [artist].
     * Returns [LyricsArtifacts] containing LRC and/or JSON content if available,
     * or null if no bundled lyrics exist for this track.
     *
     * Phase 1.4: when [artist] is known, a title match is additionally checked
     * against the candidate file's `[ar:]` tag (when present). Bundled lyrics
     * become authoritative sidecars downstream, so a same-title remix/cover by
     * another artist must not inherit them on title text alone.
     */
    fun resolveLyrics(title: String, artist: String = ""): LyricsArtifacts? {
        val cleanTitle = cleanTitle(title)
        if (cleanTitle.isBlank()) return null

        // 1. Try reading from Android AssetManager
        val fromAssets = resolveFromAssets(cleanTitle, artist)
        if (fromAssets != null) return fromAssets

        // 2. Try reading from filesystem (JVM tests / dev fallback)
        return resolveFromFileSystem(cleanTitle, artist)
    }

    private fun cleanTitle(title: String): String {
        return title
            .replace(Regex("""\s*\(.*?\)\s*"""), " ")
            .replace(Regex("""\s*\[.*?\]\s*"""), " ")
            .replace(Regex("""\s*-\s*Single.*""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*-\s*From\s+.*""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun resolveFromAssets(cleanTitle: String, artist: String): LyricsArtifacts? {
        return try {
            val assetManager = context.assets ?: return null
            val fileList = assetManager.list("lyrics") ?: return null
            if (fileList.isEmpty()) return null

            val targetBaseName = matchBaseName(cleanTitle, fileList.toList()) ?: return null

            var lrcContent: String? = null
            var jsonContent: String? = null

            if (fileList.any { it.equals("$targetBaseName.lrc", ignoreCase = true) }) {
                lrcContent = readAssetString("lyrics/$targetBaseName.lrc")
            }
            if (fileList.any { it.equals("$targetBaseName.json", ignoreCase = true) }) {
                jsonContent = readAssetString("lyrics/$targetBaseName.json")
            }

            if (!artistMatchesFile(lrcContent, artist)) return null
            if (lrcContent != null || jsonContent != null) {
                LyricsArtifacts(lrcContent, jsonContent)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readAssetString(path: String): String? {
        return try {
            context.assets.open(path).use { stream ->
                stream.bufferedReader(StandardCharsets.UTF_8).readText()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveFromFileSystem(cleanTitle: String, artist: String): LyricsArtifacts? {
        val candidateDirs = listOf(
            File("app/src/main/assets/lyrics"),
            File("../app/src/main/assets/lyrics"),
            File("lyrics-work"),
            File("../lyrics-work")
        )

        for (dir in candidateDirs) {
            if (!dir.exists() || !dir.isDirectory) continue

            // Direct check in dir
            val files = dir.listFiles() ?: continue
            val baseNames = files.map { it.nameWithoutExtension }.distinct()
            val matchedBase = matchBaseName(cleanTitle, baseNames)

            if (matchedBase != null) {
                val lrcFile = File(dir, "$matchedBase.lrc")
                val jsonFile = File(dir, "$matchedBase.json")
                val lrc = if (lrcFile.exists() && lrcFile.isFile) lrcFile.readText() else null
                val json = if (jsonFile.exists() && jsonFile.isFile) jsonFile.readText() else null
                if (!artistMatchesFile(lrc, artist)) continue
                if (lrc != null || json != null) {
                    return LyricsArtifacts(lrc, json)
                }
            }

            // Subdirectory check (e.g. lyrics-work/Barsaat/Barsaat.lrc)
            for (subDir in files.filter { it.isDirectory }) {
                if (matchesTitle(cleanTitle, subDir.name)) {
                    val lrcFile = File(subDir, "${subDir.name}.lrc")
                    val jsonFile = File(subDir, "${subDir.name}.json")
                    val lrc = if (lrcFile.exists() && lrcFile.isFile) lrcFile.readText() else null
                    val json = if (jsonFile.exists() && jsonFile.isFile) jsonFile.readText() else null
                    if (!artistMatchesFile(lrc, artist)) continue
                    if (lrc != null || json != null) {
                        return LyricsArtifacts(lrc, json)
                    }
                }
            }
        }

        return null
    }

    private fun matchBaseName(cleanTitle: String, names: Collection<String>): String? {
        val normalizedTitle = cleanTitle.lowercase(Locale.ROOT).trim()

        // 1. Exact match
        for (name in names) {
            val base = name.substringBeforeLast(".")
            if (base.lowercase(Locale.ROOT).trim() == normalizedTitle) {
                return base
            }
        }

        // 2. Contains match
        for (name in names) {
            val base = name.substringBeforeLast(".")
            val normBase = base.lowercase(Locale.ROOT).trim()
            if (normalizedTitle.contains(normBase) || normBase.contains(normalizedTitle)) {
                return base
            }
        }

        return null
    }

    private fun matchesTitle(title: String, candidate: String): Boolean {
        val t = title.lowercase(Locale.ROOT).trim()
        val c = candidate.lowercase(Locale.ROOT).trim()
        return t == c || t.contains(c) || c.contains(t)
    }

    /**
     * Phase 1.4 artist consistency for a title match. Unknown/blank requested
     * artists and files without an `[ar:]` tag keep the previous accept
     * behavior; a present tag that clearly names someone else rejects.
     */
    internal fun artistMatchesFile(lrcContent: String?, artist: String): Boolean {
        val wanted = artist.lowercase(Locale.ROOT).trim()
        if (wanted.isEmpty() || wanted == "unknown artist") return true
        val tag = AR_TAG_REGEX.find(lrcContent.orEmpty())?.groupValues?.getOrNull(1)
            ?.lowercase(Locale.ROOT)?.trim().orEmpty()
        if (tag.isEmpty()) return true
        return tag == wanted || tag.contains(wanted) || wanted.contains(tag)
    }

    private companion object {
        val AR_TAG_REGEX = Regex("""\[ar\s*:\s*([^\]]+)\]""", RegexOption.IGNORE_CASE)
    }
}
