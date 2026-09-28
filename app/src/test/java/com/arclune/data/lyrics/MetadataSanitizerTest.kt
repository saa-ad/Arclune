package com.arclune.data.lyrics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MetadataSanitizerTest {

    @Test
    fun sanitizeTitle_stripsParentheticalRemasterAndFeatureTags() {
        assertThat(MetadataSanitizer.sanitizeTitle("In The End (Remastered 2020)"))
            .isEqualTo("In The End")
        assertThat(MetadataSanitizer.sanitizeTitle("Stay (feat. Justin Bieber)"))
            .isEqualTo("Stay")
        assertThat(MetadataSanitizer.sanitizeTitle("Numb [Official Video]"))
            .isEqualTo("Numb")
        assertThat(MetadataSanitizer.sanitizeTitle("Blinding Lights (Radio Edit)"))
            .isEqualTo("Blinding Lights")
        assertThat(MetadataSanitizer.sanitizeTitle("Hotel California - 2013 Remaster"))
            .isEqualTo("Hotel California")
        assertThat(MetadataSanitizer.sanitizeTitle("Starboy {Deluxe Edition}"))
            .isEqualTo("Starboy")
    }

    @Test
    fun sanitizeTitle_whenCleanTitle_preservesOriginal() {
        assertThat(MetadataSanitizer.sanitizeTitle("Yellow")).isEqualTo("Yellow")
        assertThat(MetadataSanitizer.sanitizeTitle("Bohemian Rhapsody")).isEqualTo("Bohemian Rhapsody")
    }

    @Test
    fun sanitizeArtist_isolatesPrimaryArtist() {
        assertThat(MetadataSanitizer.sanitizeArtist("The Kid LAROI, Justin Bieber"))
            .isEqualTo("The Kid LAROI")
        assertThat(MetadataSanitizer.sanitizeArtist("David Guetta & Bebe Rexha"))
            .isEqualTo("David Guetta")
        assertThat(MetadataSanitizer.sanitizeArtist("Coldplay feat. BTS"))
            .isEqualTo("Coldplay")
        assertThat(MetadataSanitizer.sanitizeArtist("Eminem ft. Rihanna"))
            .isEqualTo("Eminem")
        assertThat(MetadataSanitizer.sanitizeArtist("Marshmello x Khalid"))
            .isEqualTo("Marshmello")
        assertThat(MetadataSanitizer.sanitizeArtist("Post Malone with Swae Lee"))
            .isEqualTo("Post Malone")
    }

    @Test
    fun sanitizeArtist_whenSingleArtist_preservesOriginal() {
        assertThat(MetadataSanitizer.sanitizeArtist("Coldplay")).isEqualTo("Coldplay")
        assertThat(MetadataSanitizer.sanitizeArtist("Adele")).isEqualTo("Adele")
    }

    @Test
    fun sanitize_returnsSanitizedTitleAndArtist() {
        val result = MetadataSanitizer.sanitize(
            title = "Closer (feat. Halsey) [Official Lyric Video]",
            artist = "The Chainsmokers, Halsey"
        )
        assertThat(result.title).isEqualTo("Closer")
        assertThat(result.artist).isEqualTo("The Chainsmokers")
    }
}
