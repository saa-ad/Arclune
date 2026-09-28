package com.arclune.data.download

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Demo authorized source for testing and demonstrating Phase 9 download architecture.
 * Only items with provider == "Demo" or title == "Demo Download" are considered downloadable.
 * All iTunes items remain NotDownloadable.
 *
 * The download URL points to a small public file suitable for testing.
 * In production tests, MockWebServer provides the content.
 */
@Singleton
class DemoAuthorizedDownloadSource @Inject constructor() : AuthorizedDownloadSource {
    override suspend fun getCapability(item: DiscoveryItem): DownloadCapability {
        val isDemo = item.provider.equals("Demo", ignoreCase = true) ||
            item.title.equals("Demo Download", ignoreCase = true) ||
            item.providerItemId.startsWith("demo_")

        return if (isDemo) {
            // Small public file for demo; in tests MockWebServer will intercept
            val url = item.previewUrl ?: "https://www.w3.org/WAI/ER/tests/xhtml/testfiles/resources/pdf/dummy.pdf"
            val safeName = sanitizeFileName("${item.title}-${item.providerItemId}.mp3")
            val lrcUrl = item.extra["lyricsLrcUrl"] ?: item.extra["lyricsUrl"]
            val jsonUrl = item.extra["lyricsJsonUrl"]
            val lrcContent = item.extra["lyricsLrc"] ?: item.extra["lrcContent"]
            val jsonContent = item.extra["lyricsJson"] ?: item.extra["jsonContent"]
            val lrcPath = item.extra["lyricsLrcPath"] ?: item.extra["lyricsPath"]
            val jsonPath = item.extra["lyricsJsonPath"]
            DownloadCapability.Downloadable(
                sourceUrl = url,
                fileName = safeName,
                totalBytes = null,
                lyricsLrcUrl = lrcUrl,
                lyricsJsonUrl = jsonUrl,
                lyricsLrcContent = lrcContent,
                lyricsJsonContent = jsonContent,
                lyricsLrcPath = lrcPath,
                lyricsJsonPath = jsonPath
            )
        } else {
            DownloadCapability.NotDownloadable
        }
    }

    private fun sanitizeFileName(name: String): String {
        // Remove path traversal, illegal chars, limit length
        var sanitized = name.replace(Regex("[/\\\\:*?\"<>|]"), "_")
        sanitized = sanitized.replace(Regex("\\.\\."), "_")
        sanitized = sanitized.trim()
        if (sanitized.isBlank()) sanitized = "download_${System.currentTimeMillis()}.mp3"
        if (sanitized.length > 100) sanitized = sanitized.take(100)
        if (!sanitized.contains(".")) sanitized += ".mp3"
        return sanitized
    }
}
