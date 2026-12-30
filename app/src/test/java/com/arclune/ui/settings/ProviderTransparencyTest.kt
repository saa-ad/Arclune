package com.arclune.ui.settings

import com.arclune.data.lyrics.LyricsProviderNames
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Transparency-contract tests for Settings → About.
 *
 * The Providers page and the legal section are data-driven
 * ([ProviderTransparency]); these tests pin that the data only names real
 * integrated services with capabilities, and that the legal copy stays
 * factual (ownership, trademarks, terms live with the services — no grant
 * of rights, no liability claims).
 */
class ProviderTransparencyTest {

    @Test
    fun services_coverEveryIntegratedDiscoveryProvider() {
        val ids = ProviderTransparency.services.map { it.id }
        assertThat(ids).containsAtLeast(
            "jiosaavn",
            "itunes",
            "musopen",
            "ccmixter",
            "openverse"
        )
        assertThat(ids).doesNotContain("jamendo")
        assertThat(ids).doesNotContain("internet_archive")
    }

    @Test
    fun services_haveUniqueIdsAndCapabilities() {
        val services = ProviderTransparency.services
        assertThat(services).isNotEmpty()
        assertThat(services.map { it.id }).containsNoDuplicates()
        for (service in services) {
            assertThat(service.name).isNotEmpty()
            assertThat(service.capabilities).isNotEmpty()
        }
    }

    @Test
    fun services_includeLyricsRetrieval() {
        val lyrics = ProviderTransparency.services.firstOrNull { it.id == "lyrics" }
        assertThat(lyrics).isNotNull()
        assertThat(lyrics!!.capabilities).contains("Lyrics")
    }

    @Test
    fun legalTitle_andContent_areProfessionalAndFactual() {
        assertThat(ProviderTransparency.LEGAL_TITLE).isEqualTo("Sources, Attribution & Licensing")
        assertThat(ProviderTransparency.LEGAL_TITLE.lowercase()).doesNotContain("sue")
        val body = ProviderTransparency.legalParagraphs.joinToString("\n")
        assertThat(body).contains("does not own")
        assertThat(body).contains("trademarks")
        assertThat(body).contains("open-source licenses")
    }

    @Test
    fun legalContent_makesNoProtectiveClaims() {
        val body = ProviderTransparency.legalParagraphs.joinToString("\n").lowercase()
        assertThat(body).doesNotContain("eliminates liability")
        assertThat(body).doesNotContain("legally immune")
        assertThat(body).doesNotContain("100% legal")
        assertThat(body).doesNotContain("lawsuit-proof")
    }

    @Test
    fun internalLyricsProviderNames_remainAvailable() {
        assertThat(LyricsProviderNames.displayName("lrclib")).isEqualTo("LRCLIB")
        assertThat(LyricsProviderNames.displayName("qq")).isEqualTo("QQ Music")
        assertThat(LyricsProviderNames.displayName("kugou")).isEqualTo("KuGou")
        assertThat(LyricsProviderNames.displayName("lrclib")).isNotEmpty()
    }
}
