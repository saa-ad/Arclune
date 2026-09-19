package com.arclune.data.media

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ArtworkDataSourceTest {

    private val artworkDataSource = ArtworkDataSource()

    @Test
    fun getArtworkUriForAlbum_withZeroOrNegativeAlbumId_returnsNull() {
        assertThat(artworkDataSource.getArtworkUriForAlbum(0L)).isNull()
        assertThat(artworkDataSource.getArtworkUriForAlbum(-1L)).isNull()
        assertThat(artworkDataSource.getArtworkUriForAlbum(-100L)).isNull()
    }
}
