package com.arclune.data.discovery

import com.arclune.data.discovery.archiveorg.ArchiveOrgMusicProvider
import com.arclune.data.discovery.ccmixter.CcMixterMusicProvider
import com.arclune.data.discovery.html.HtmlMusicProvider
import com.arclune.data.discovery.jamendo.JamendoMusicProvider
import com.arclune.data.discovery.jiosaavn.JioSaavnNativeProvider
import com.arclune.data.discovery.musopen.MusopenMusicProvider
import com.arclune.data.discovery.openverse.OpenverseMusicProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.mockito.Mockito.mock

class YouTubeTeardownVerificationTest {

    @Test
    fun provideMusicProviderList_containsNoYouTubeMusicProvider() {
        val jamendo = mock(JamendoMusicProvider::class.java).apply {
            org.mockito.Mockito.`when`(providerId).thenReturn("jamendo")
            org.mockito.Mockito.`when`(providerName).thenReturn("Jamendo")
        }
        val internetArchive = mock(ArchiveOrgMusicProvider::class.java).apply {
            org.mockito.Mockito.`when`(providerId).thenReturn("archive")
            org.mockito.Mockito.`when`(providerName).thenReturn("Internet Archive")
        }
        val musopen = mock(MusopenMusicProvider::class.java).apply {
            org.mockito.Mockito.`when`(providerId).thenReturn("musopen")
            org.mockito.Mockito.`when`(providerName).thenReturn("Musopen")
        }
        val ccMixter = mock(CcMixterMusicProvider::class.java).apply {
            org.mockito.Mockito.`when`(providerId).thenReturn("ccmixter")
            org.mockito.Mockito.`when`(providerName).thenReturn("ccMixter")
        }
        val openverse = mock(OpenverseMusicProvider::class.java).apply {
            org.mockito.Mockito.`when`(providerId).thenReturn("openverse")
            org.mockito.Mockito.`when`(providerName).thenReturn("Openverse")
        }
        val mp3pm = mock(HtmlMusicProvider::class.java).apply {
            org.mockito.Mockito.`when`(providerId).thenReturn("mp3pm")
            org.mockito.Mockito.`when`(providerName).thenReturn("MP3.pm")
        }
        val jiosaavn = mock(JioSaavnNativeProvider::class.java).apply {
            org.mockito.Mockito.`when`(providerId).thenReturn("jiosaavn")
            org.mockito.Mockito.`when`(providerName).thenReturn("JioSaavn")
        }

        val providers = NetworkModule.provideMusicProviderList(
            jamendo = jamendo,
            internetArchive = internetArchive,
            musopen = musopen,
            ccMixter = ccMixter,
            openverse = openverse,
            mp3pm = mp3pm,
            jiosaavn = jiosaavn
        )

        // Must not contain any YouTube Music provider
        for (provider in providers) {
            assertThat(provider.providerId.lowercase()).isNotEqualTo("youtubemusic")
            assertThat(provider.providerId.lowercase()).isNotEqualTo("youtube")
            assertThat(provider.providerName.lowercase()).doesNotContain("youtube")
        }

        val providerIds = providers.map { it.providerId }
        assertThat(providerIds).doesNotContain("youtubemusic")
        assertThat(providerIds).doesNotContain("youtube")
    }
}
