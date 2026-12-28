package com.arclune.data.download

import com.arclune.domain.provider.ProviderFormatter
import java.io.File
import java.io.FileInputStream
import java.util.Locale

sealed interface AudioValidationResult {
    data class Valid(val detectedFormat: String) : AudioValidationResult
    data class Invalid(val reason: String) : AudioValidationResult
}

/**
 * Provider-neutral, bounded-memory helpers for offline audio container validation
 * and collision-free cover artwork path resolution.
 *
 * Reads at most [HEADER_READ_BYTES] from disk — never loads full audio files into memory.
 */
object DownloadIntegrity {

    private const val HEADER_READ_BYTES = 64

    private val FORBIDDEN_HEADER_NAMES = setOf(
        "cookie",
        "set-cookie",
        "authorization",
        "proxy-authorization",
        "x-goog-visitor-id",
        "x-youtube-client-name",
        "x-youtube-client-version"
    )

    private val ALLOWED_OPTIONAL_HEADER_NAMES = setOf(
        "referer",
        "origin",
        "accept",
        "accept-language",
        "user-agent"
    )

    private val ISO_BMFF_BOX_TYPES = setOf("ftyp", "moov", "mdat", "free", "skip", "wide", "styp", "sidx")

    /**
     * Filters provider-supplied download request headers to safe, non-sensitive values.
     * Never allows Cookie, Authorization, Proxy-Authorization, or session/anti-bot tokens.
     */
    fun sanitizeRequestHeaders(headers: Map<String, String>): Map<String, String> {
        if (headers.isEmpty()) return emptyMap()
        val out = linkedMapOf<String, String>()
        for ((rawKey, rawValue) in headers) {
            val key = rawKey.trim()
            val value = rawValue.trim()
            if (key.isEmpty() || value.isEmpty()) continue
            val lower = key.lowercase(Locale.ROOT)
            if (lower in FORBIDDEN_HEADER_NAMES) continue
            if (lower !in ALLOWED_OPTIONAL_HEADER_NAMES) continue
            // Guard against CRLF header injection
            if (key.contains('\r') || key.contains('\n') || value.contains('\r') || value.contains('\n')) continue
            out[key] = value
        }
        return out
    }

    /**
     * Returns the canonical, collision-free cover filename for a provider item.
     */
    fun namespacedCoverFileName(providerId: String?, providerItemId: String): String {
        val canonicalPid = ProviderFormatter.canonicalProviderId(providerId)
            .ifBlank { providerId?.trim()?.lowercase(Locale.ROOT).orEmpty() }
            .ifBlank { "unknown" }
            .replace(SAFE_NAME_REGEX, "_")
        val safeItemId = providerItemId.trim()
            .replace(SAFE_NAME_REGEX, "_")
            .ifBlank { "item" }
        return "${canonicalPid}_${safeItemId}.jpg"
    }

    /**
     * Resolves an existing cover file in [coversDir], preferring the provider-namespaced
     * filename and falling back to the legacy `${providerItemId}.jpg` path without deleting it.
     */
    fun resolveExistingCoverFile(
        coversDir: File,
        providerId: String?,
        providerItemId: String
    ): File? {
        if (!coversDir.exists() || !coversDir.isDirectory) return null
        val namespaced = File(coversDir, namespacedCoverFileName(providerId, providerItemId))
        if (namespaced.exists() && namespaced.isFile && namespaced.length() > 0L) {
            return namespaced
        }
        val legacy = File(coversDir, "${providerItemId}.jpg")
        if (legacy.exists() && legacy.isFile && legacy.length() > 0L) {
            return legacy
        }
        return null
    }

    /**
     * Validates a candidate offline audio file by inspecting only the first [HEADER_READ_BYTES] bytes.
     * Rejects empty/tiny files, HTML/JSON/XML error pages (even if served with an audio Content-Type),
     * and files whose header matches no supported audio container signature.
     */
    fun validateAudioContainer(
        file: File,
        expectedExtension: String? = file.extension
    ): AudioValidationResult {
        if (!file.exists() || !file.isFile) {
            return AudioValidationResult.Invalid("Downloaded audio file is missing")
        }
        val size = file.length()
        if (size < 8L) {
            return AudioValidationResult.Invalid("Downloaded audio file is too small ($size bytes)")
        }

        val header = ByteArray(HEADER_READ_BYTES.coerceAtMost(size.toInt()))
        val bytesRead = try {
            FileInputStream(file).use { it.read(header) }
        } catch (_: Exception) {
            return AudioValidationResult.Invalid("Unable to read downloaded audio header")
        }
        if (bytesRead < 8) {
            return AudioValidationResult.Invalid("Downloaded audio header is incomplete ($bytesRead bytes)")
        }

        if (looksLikeTextErrorPayload(header, bytesRead)) {
            return AudioValidationResult.Invalid("Server returned text/HTML/JSON error data instead of audio")
        }

        val detected = detectContainerFormat(header, bytesRead)
            ?: return AudioValidationResult.Invalid("Unrecognized or corrupt audio file format")

        val ext = expectedExtension?.trim()?.lowercase(Locale.ROOT)?.removePrefix(".").orEmpty()
        if (ext.isNotEmpty() && !isFormatCompatibleWithExtension(detected, ext)) {
            return AudioValidationResult.Invalid(
                "Downloaded content format ($detected) does not match expected container (.$ext)"
            )
        }
        return AudioValidationResult.Valid(detected)
    }

    internal fun detectContainerFormat(header: ByteArray, length: Int): String? {
        if (length < 4) return null

        // WebM / Matroska EBML header: 1A 45 DF A3
        if (header[0] == 0x1A.toByte() &&
            header[1] == 0x45.toByte() &&
            header[2] == 0xDF.toByte() &&
            header[3] == 0xA3.toByte()
        ) {
            return "webm"
        }

        // FLAC: "fLaC"
        if (matchesAscii(header, length, 0, "fLaC")) {
            return "flac"
        }

        // Ogg / Opus / Vorbis: "OggS"
        if (matchesAscii(header, length, 0, "OggS")) {
            return "ogg"
        }

        // WAV: "RIFF" + 4-byte size + "WAVE"
        if (length >= 12 &&
            matchesAscii(header, length, 0, "RIFF") &&
            matchesAscii(header, length, 8, "WAVE")
        ) {
            return "wav"
        }

        // MP4 / M4A / AAC-in-MP4 ISO BMFF box header
        if (length >= 8 && isIsoBmffHeader(header, length)) {
            return "mp4"
        }

        // MP3 with ID3v2 tag
        if (matchesAscii(header, length, 0, "ID3")) {
            return "mp3"
        }

        // Raw MP3 MPEG audio frame sync (11 set bits + valid version/layer/bitrate/sample-rate)
        if (isValidMpegFrameSync(header, length)) {
            return "mp3"
        }

        return null
    }

    private fun isIsoBmffHeader(header: ByteArray, length: Int): Boolean {
        val boxType = String(header, 4, 4, Charsets.US_ASCII)
        if (boxType !in ISO_BMFF_BOX_TYPES) return false
        val boxSize = ((header[0].toLong() and 0xFFL) shl 24) or
            ((header[1].toLong() and 0xFFL) shl 16) or
            ((header[2].toLong() and 0xFFL) shl 8) or
            (header[3].toLong() and 0xFFL)
        // Size 0 = box extends to EOF, 1 = 64-bit extended size, >= 8 = standard valid box size
        return boxSize == 0L || boxSize == 1L || boxSize >= 8L
    }

    private fun isValidMpegFrameSync(header: ByteArray, length: Int): Boolean {
        if (length < 4) return false
        val b0 = header[0].toInt() and 0xFF
        val b1 = header[1].toInt() and 0xFF
        val b2 = header[2].toInt() and 0xFF
        if (b0 != 0xFF || (b1 and 0xE0) != 0xE0) return false
        val versionBits = (b1 shr 3) and 0x03 // 01 is reserved
        val layerBits = (b1 shr 1) and 0x03   // 00 is reserved
        val bitrateIdx = (b2 shr 4) and 0x0F  // 1111 is bad
        val sampleRateIdx = (b2 shr 2) and 0x03 // 11 is reserved
        return versionBits != 0x01 &&
            layerBits != 0x00 &&
            bitrateIdx != 0x0F &&
            sampleRateIdx != 0x03
    }

    private fun looksLikeTextErrorPayload(header: ByteArray, length: Int): Boolean {
        var idx = 0
        // Skip optional UTF-8 BOM
        if (length >= 3 &&
            header[0] == 0xEF.toByte() &&
            header[1] == 0xBB.toByte() &&
            header[2] == 0xBF.toByte()
        ) {
            idx = 3
        }
        while (idx < length && header[idx].toInt().toChar().isWhitespace()) {
            idx++
        }
        if (idx >= length) return false
        val prefix = String(header, idx, (length - idx).coerceAtMost(24), Charsets.US_ASCII)
            .lowercase(Locale.ROOT)
        return prefix.startsWith("<!doctype") ||
            prefix.startsWith("<html") ||
            prefix.startsWith("<?xml") ||
            prefix.startsWith("<error") ||
            prefix.startsWith("{\"") ||
            prefix.startsWith("{\\n") ||
            prefix.startsWith("[{") ||
            prefix.startsWith("error:")
    }

    private fun matchesAscii(header: ByteArray, length: Int, offset: Int, token: String): Boolean {
        if (offset + token.length > length) return false
        for (i in token.indices) {
            if (header[offset + i].toInt().toChar() != token[i]) return false
        }
        return true
    }

    private fun isFormatCompatibleWithExtension(detected: String, ext: String): Boolean = when (detected) {
        "webm" -> ext == "webm"
        "mp4" -> ext in setOf("m4a", "mp4", "m4b", "aac")
        "mp3" -> ext == "mp3"
        "flac" -> ext == "flac"
        "ogg" -> ext in setOf("ogg", "oga", "opus")
        "wav" -> ext == "wav"
        else -> false
    }

    private val SAFE_NAME_REGEX = Regex("[^a-zA-Z0-9._-]")
}
