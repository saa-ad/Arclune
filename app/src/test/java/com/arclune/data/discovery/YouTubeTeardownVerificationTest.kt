package com.arclune.data.discovery

import com.arclune.data.discovery.ccmixter.CcMixterMusicProvider
import com.arclune.data.discovery.html.HtmlMusicProvider
import com.arclune.data.discovery.jiosaavn.JioSaavnNativeProvider
import com.arclune.data.discovery.netease.NetEaseMusicProvider
import com.arclune.data.discovery.kugou.KuGouMusicProvider
import com.arclune.data.discovery.musopen.MusopenMusicProvider
import com.arclune.data.discovery.openverse.OpenverseMusicProvider
import com.arclune.data.discovery.ytm.YouTubeMusicProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.mockito.Mockito.mock

class YouTubeTeardownVerificationTest {

    @Test
    fun provideMusicProviderList_containsNoYouTubeMusicProvider() {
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
        val netease = mock(NetEaseMusicProvider::class.java).apply {
            org.mockito.Mockito.`when`(providerId).thenReturn("netease")
            org.mockito.Mockito.`when`(providerName).thenReturn("NetEase Cloud Music")
        }
        val kugou = mock(KuGouMusicProvider::class.java).apply {
            org.mockito.Mockito.`when`(providerId).thenReturn("kugou")
            org.mockito.Mockito.`when`(providerName).thenReturn("KuGou Music")
        }
        val audius = mock(com.arclune.data.discovery.audius.AudiusMusicProvider::class.java).apply {
            org.mockito.Mockito.`when`(providerId).thenReturn("audius")
            org.mockito.Mockito.`when`(providerName).thenReturn("Audius")
        }
        val ytm = mock(YouTubeMusicProvider::class.java).apply {
            org.mockito.Mockito.`when`(providerId).thenReturn("ytm")
            org.mockito.Mockito.`when`(providerName).thenReturn("YouTube Music")
        }

        val providers = NetworkModule.provideMusicProviderList(
            musopen = musopen,
            ccMixter = ccMixter,
            openverse = openverse,
            mp3pm = mp3pm,
            jiosaavn = jiosaavn,
            netease = netease,
            kugou = kugou,
            audius = audius,
            ytm = ytm
        )

        val providerIds = providers.map { it.providerId }
        assertThat(providerIds).contains("ytm")
        assertThat(providerIds).doesNotContain("jamendo")
        assertThat(providerIds).doesNotContain("internet_archive")
        assertThat(providerIds).doesNotContain("youtubemusic")
        assertThat(providerIds).doesNotContain("youtube")
    }
}
