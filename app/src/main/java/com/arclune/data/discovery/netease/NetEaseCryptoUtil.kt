package com.arclune.data.discovery.netease

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptographic and formatting utility for NetEase Cloud Music API integrations.
 * Provides AES-128-ECB PKCS5 encryption/decryption, MD5 hashing, and EAPI payload framing.
 */
object NetEaseCryptoUtil {

    private const val EAPI_KEY = "e82ckenh8dichen8"

    fun aesEcbEncrypt(data: ByteArray, key: ByteArray = EAPI_KEY.toByteArray(StandardCharsets.UTF_8)): ByteArray {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        return cipher.doFinal(data)
    }

    fun aesEcbDecrypt(data: ByteArray, key: ByteArray = EAPI_KEY.toByteArray(StandardCharsets.UTF_8)): ByteArray {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
        return cipher.doFinal(data)
    }

    fun bytesToHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            sb.append(String.format("%02X", b))
        }
        return sb.toString()
    }

    fun md5Hex(input: String): String {
        val md = MessageDigest.getInstance("MD5")
        val digest = md.digest(input.toByteArray(StandardCharsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    /**
     * Builds encrypted EAPI params payload for NetEase /eapi endpoints.
     */
    fun buildEapiParams(path: String, payloadJson: String): String {
        val message = "nobody" + path + "use" + payloadJson + "md5forencrypt"
        val digest = md5Hex(message)
        val dataStr = "$path-36cd479b6b5-$payloadJson-36cd479b6b5-$digest"
        val encrypted = aesEcbEncrypt(dataStr.toByteArray(StandardCharsets.UTF_8))
        return bytesToHex(encrypted)
    }

    /**
     * Decrypts EAPI response bytes if encrypted, or returns raw string if already plaintext JSON.
     */
    fun decryptEapiResponse(responseBytes: ByteArray): String {
        if (responseBytes.isEmpty()) return ""
        val trimmed = responseBytes.dropWhile { it == ' '.code.toByte() || it == '\n'.code.toByte() || it == '\r'.code.toByte() }
        if (trimmed.isNotEmpty() && trimmed.first() == '{'.code.toByte()) {
            return String(responseBytes, StandardCharsets.UTF_8)
        }
        return try {
            val decrypted = aesEcbDecrypt(responseBytes)
            String(decrypted, StandardCharsets.UTF_8)
        } catch (_: Exception) {
            String(responseBytes, StandardCharsets.UTF_8)
        }
    }

    /**
     * Upgrades NetEase artwork URL to 500x500 high resolution if supported.
     */
    fun upgradeArtworkUrl(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val cleanUrl = rawUrl.substringBefore("?")
        return "$cleanUrl?param=500y500"
    }
}
