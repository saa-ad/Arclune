package com.arclune.data.media

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MediaStoreMappingTest {

    @Test
    fun cleanMetadata_withNullOrBlank_returnsNull() {
        assertThat(MediaStoreDataSource.cleanMetadata(null)).isNull()
        assertThat(MediaStoreDataSource.cleanMetadata("")).isNull()
        assertThat(MediaStoreDataSource.cleanMetadata("   ")).isNull()
    }

    @Test
    fun cleanMetadata_withUnknownVariants_returnsNull() {
        assertThat(MediaStoreDataSource.cleanMetadata("<unknown>")).isNull()
        assertThat(MediaStoreDataSource.cleanMetadata("<Unknown>")).isNull()
        assertThat(MediaStoreDataSource.cleanMetadata("unknown")).isNull()
        assertThat(MediaStoreDataSource.cleanMetadata("UNKNOWN")).isNull()
        assertThat(MediaStoreDataSource.cleanMetadata("  <unknown>  ")).isNull()
    }

    @Test
    fun cleanMetadata_withValidMetadata_returnsTrimmedString() {
        assertThat(MediaStoreDataSource.cleanMetadata("Midnight City")).isEqualTo("Midnight City")
        assertThat(MediaStoreDataSource.cleanMetadata("  M83  ")).isEqualTo("M83")
    }

    @Test
    fun sanitizeDisplayName_withExtensions_stripsExtensionCorrectly() {
        assertThat(MediaStoreDataSource.sanitizeDisplayName("track_01.mp3")).isEqualTo("track_01")
        assertThat(MediaStoreDataSource.sanitizeDisplayName("my.favorite.song.flac")).isEqualTo("my.favorite.song")
        assertThat(MediaStoreDataSource.sanitizeDisplayName("audio.wav")).isEqualTo("audio")
    }

    @Test
    fun sanitizeDisplayName_withoutExtension_returnsOriginalString() {
        assertThat(MediaStoreDataSource.sanitizeDisplayName("audio_recording")).isEqualTo("audio_recording")
        assertThat(MediaStoreDataSource.sanitizeDisplayName(null)).isNull()
        assertThat(MediaStoreDataSource.sanitizeDisplayName("   ")).isNull()
    }
}
