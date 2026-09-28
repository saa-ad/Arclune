package com.arclune.data.discovery.jiosaavn

import java.nio.charset.StandardCharsets
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * Utility for native DES-ECB string decoding and string manipulation for JioSaavn payloads.
 *
 * Implements client-side cryptographic decoding without external libraries, using Java/Android
 * standard library `javax.crypto.Cipher`.
 */
object DesDecoderUtil {

    private const val ALGORITHM = "DES"
    private const val TRANSFORMATION = "DES/ECB/PKCS5Padding"
    private const val SECRET_KEY = "38346591"

    /**
     * Decodes and decrypts a DES-ECB encrypted media URL string from JioSaavn.
     *
     * Transformation: "DES/ECB/PKCS5Padding"
     * Key: "38346591"
     *
     * @param encryptedBase64 Raw encrypted media URL from upstream response
     * @return Decrypted HTTP(S) media URL or null if invalid or failed
     */
    fun decryptMediaUrl(encryptedBase64: String?): String? {
        if (encryptedBase64.isNullOrBlank()) return null
        return try {
            val keyBytes = SECRET_KEY.toByteArray(StandardCharsets.UTF_8)
            val keySpec = SecretKeySpec(keyBytes, ALGORITHM)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, keySpec)

            val trimmed = encryptedBase64.trim()
            val decodedBytes = try {
                Base64.getDecoder().decode(trimmed)
            } catch (_: IllegalArgumentException) {
                Base64.getUrlDecoder().decode(trimmed)
            }

            val decryptedBytes = cipher.doFinal(decodedBytes)
            val decryptedUrl = String(decryptedBytes, StandardCharsets.UTF_8).trim()
            if (decryptedUrl.startsWith("http://") || decryptedUrl.startsWith("https://")) {
                decryptedUrl
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Resolves the target bitrate by replacing the `_96.mp4` substring with `_320.mp4`
     * (or `_160.mp4` if 320kbps is unavailable).
     *
     * @param mediaUrl Direct CDN stream URL (typically ending in `_96.mp4`)
     * @param has320Kbps Whether 320kbps is available according to upstream metadata
     * @param targetBitrate Desired bitrate (defaults to 320)
     * @return Upgraded stream URL
     */
    fun selectBitrateUrl(
        mediaUrl: String?,
        has320Kbps: Boolean = true,
        targetBitrate: Int = 320
    ): String? {
        if (mediaUrl.isNullOrBlank()) return null
        val targetSuffix = if (has320Kbps && targetBitrate >= 320) {
            "_320.mp4"
        } else if (targetBitrate >= 160) {
            "_160.mp4"
        } else {
            "_96.mp4"
        }

        return mediaUrl
            .replace("_96.mp4", targetSuffix)
            .replace("_48.mp4", targetSuffix)
            .replace("_160.mp4", targetSuffix)
    }

    /**
     * Upgrades low-resolution artwork URLs (e.g., 150x150, 50x50) to high-resolution (500x500).
     */
    fun upgradeArtworkUrl(artworkUrl: String?): String? {
        if (artworkUrl.isNullOrBlank()) return null
        return artworkUrl.trim()
            .replace("150x150", "500x500")
            .replace("50x50", "500x500")
            .replace("http://", "https://")
    }

    /**
     * Decodes basic and numeric HTML entities for song titles and artist names.
     * E.g., `&amp;` -> `&`, `&#039;` -> `'`, `&quot;` -> `"`.
     */
    fun decodeHtmlEntities(input: String?): String {
        if (input.isNullOrBlank()) return ""
        var result = input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")

        // Numeric decimal entities: &#123;
        val decRegex = Regex("&#(\\d+);")
        result = decRegex.replace(result) { matchResult ->
            val code = matchResult.groupValues[1].toIntOrNull()
            if (code != null && code in 0..0x10FFFF) {
                Character.toChars(code).concatToString()
            } else {
                matchResult.value
            }
        }

        // Numeric hex entities: &#x1f;
        val hexRegex = Regex("&#x([0-9a-fA-F]+);")
        result = hexRegex.replace(result) { matchResult ->
            val code = matchResult.groupValues[1].toIntOrNull(16)
            if (code != null && code in 0..0x10FFFF) {
                Character.toChars(code).concatToString()
            } else {
                matchResult.value
            }
        }

        return result.trim()
    }
}
