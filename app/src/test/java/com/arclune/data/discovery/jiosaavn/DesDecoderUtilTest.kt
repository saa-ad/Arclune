package com.arclune.data.discovery.jiosaavn

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DesDecoderUtilTest {

    @Test
    fun decryptMediaUrl_withValidCiphertext_decryptsSuccessfully() {
        val encrypted = "ID2ieOjCrwfgWvL5sXl4B1ImC5QfbsDyok8+Kkj4UVVjmqr+I7Pa/cfiBl0GDvlxr/4/xBOO0rPWqTqdHcZrbhw7tS9a8Gtq"
        val decrypted = DesDecoderUtil.decryptMediaUrl(encrypted)
        assertThat(decrypted).isEqualTo("https://aac.saavncdn.com/508/a35c046d7dd92e617b4db70036dd1651_96.mp4")
    }

    @Test
    fun decryptMediaUrl_withNullOrEmptyOrInvalid_returnsNull() {
        assertThat(DesDecoderUtil.decryptMediaUrl(null)).isNull()
        assertThat(DesDecoderUtil.decryptMediaUrl("")).isNull()
        assertThat(DesDecoderUtil.decryptMediaUrl("   ")).isNull()
        assertThat(DesDecoderUtil.decryptMediaUrl("invalid_base64!!!")).isNull()
        assertThat(DesDecoderUtil.decryptMediaUrl("bm90YW5lbmNyeXB0ZWR1cmw=")).isNull()
    }

    @Test
    fun selectBitrateUrl_when320Available_upgradesTo320() {
        val base96 = "https://aac.saavncdn.com/508/sample_96.mp4"
        val upgraded = DesDecoderUtil.selectBitrateUrl(base96, has320Kbps = true, targetBitrate = 320)
        assertThat(upgraded).isEqualTo("https://aac.saavncdn.com/508/sample_320.mp4")
    }

    @Test
    fun selectBitrateUrl_when320NotAvailable_fallsBackTo160() {
        val base96 = "https://aac.saavncdn.com/508/sample_96.mp4"
        val upgraded = DesDecoderUtil.selectBitrateUrl(base96, has320Kbps = false, targetBitrate = 320)
        assertThat(upgraded).isEqualTo("https://aac.saavncdn.com/508/sample_160.mp4")
    }

    @Test
    fun selectBitrateUrl_withNull_returnsNull() {
        assertThat(DesDecoderUtil.selectBitrateUrl(null)).isNull()
        assertThat(DesDecoderUtil.selectBitrateUrl("")).isNull()
    }

    @Test
    fun upgradeArtworkUrl_replaces150x150With500x500AndUpgradesHttp() {
        val lowRes = "http://c.saavncdn.com/508/album-150x150.jpg"
        val highRes = DesDecoderUtil.upgradeArtworkUrl(lowRes)
        assertThat(highRes).isEqualTo("https://c.saavncdn.com/508/album-500x500.jpg")
    }

    @Test
    fun upgradeArtworkUrl_replaces50x50With500x500() {
        val lowRes = "https://c.saavncdn.com/508/album-50x50.jpg"
        val highRes = DesDecoderUtil.upgradeArtworkUrl(lowRes)
        assertThat(highRes).isEqualTo("https://c.saavncdn.com/508/album-500x500.jpg")
    }

    @Test
    fun decodeHtmlEntities_decodesNamedEntities() {
        assertThat(DesDecoderUtil.decodeHtmlEntities("Rock &amp; Roll")).isEqualTo("Rock & Roll")
        assertThat(DesDecoderUtil.decodeHtmlEntities("&quot;Taare&quot;")).isEqualTo("\"Taare\"")
        assertThat(DesDecoderUtil.decodeHtmlEntities("It&#039;s My Life")).isEqualTo("It's My Life")
        assertThat(DesDecoderUtil.decodeHtmlEntities("Don&apos;t Stop")).isEqualTo("Don't Stop")
        assertThat(DesDecoderUtil.decodeHtmlEntities("A &lt; B &gt; C")).isEqualTo("A < B > C")
        assertThat(DesDecoderUtil.decodeHtmlEntities("Hello&nbsp;World")).isEqualTo("Hello World")
    }

    @Test
    fun decodeHtmlEntities_decodesNumericEntities() {
        assertThat(DesDecoderUtil.decodeHtmlEntities("A &#38; B")).isEqualTo("A & B")
        assertThat(DesDecoderUtil.decodeHtmlEntities("A &#x26; B")).isEqualTo("A & B")
    }
}
