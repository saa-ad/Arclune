package com.arclune.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class MediaIdTest {

    @Test
    fun mediaId_validValue() {
        val id = MediaId("song_123")
        assertThat(id.value).isEqualTo("song_123")
        assertThat(id.toString()).isEqualTo("song_123")
    }

    @Test
    fun mediaId_blankValue_throwsException() {
        assertThrows(IllegalArgumentException::class.java) {
            MediaId("")
        }
        assertThrows(IllegalArgumentException::class.java) {
            MediaId("   ")
        }
    }
}
