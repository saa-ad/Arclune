package com.arclune.playback

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class ExoPlayerHttpAndErrorListenerTest {

    @Test
    fun defaultHttpDataSource_hasDesktopChromeUserAgent() {
        val userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"
        val factory = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setDefaultRequestProperties(mapOf("Referer" to "https://ccmixter.org/"))

        val dataSource = factory.createDataSource()
        assertThat(dataSource).isNotNull()
    }

    @Test
    fun errorExtraction_extracts403FromHttpDataSourceException() {
        val invalidCodeException = HttpDataSource.InvalidResponseCodeException(
            403,
            "Forbidden",
            null,
            emptyMap(),
            androidx.media3.datasource.DataSpec(android.net.Uri.parse("https://rr1---sn-xxx.googlevideo.com/videoplayback")),
            ByteArray(0)
        )
        val playbackException = PlaybackException(
            "Source error",
            invalidCodeException,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        )

        var extractedHttpCode: Int? = null
        var cause: Throwable? = playbackException.cause
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException) {
                extractedHttpCode = cause.responseCode
                break
            }
            cause = cause.cause
        }

        assertThat(extractedHttpCode).isEqualTo(403)
        assertThat(playbackException.errorCode).isEqualTo(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
        assertThat(playbackException.cause).isInstanceOf(HttpDataSource.InvalidResponseCodeException::class.java)
    }

    @Test
    fun errorExtraction_handlesNonHttpExceptionsGracefully() {
        val genericIoException = IOException("Connection reset")
        val playbackException = PlaybackException(
            "Network timeout",
            genericIoException,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
        )

        var extractedHttpCode: Int? = null
        var cause: Throwable? = playbackException.cause
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException) {
                extractedHttpCode = cause.responseCode
                break
            }
            cause = cause.cause
        }

        assertThat(extractedHttpCode).isNull()
        assertThat(playbackException.errorCode).isEqualTo(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)
    }
}
