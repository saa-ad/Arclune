package com.arclune.core.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FileUtilsTest {

    @Test
    fun getExtension_validExtension() {
        assertThat(FileUtils.getExtension("track.mp3")).isEqualTo("mp3")
        assertThat(FileUtils.getExtension("album.art.FLAC")).isEqualTo("flac")
    }

    @Test
    fun getExtension_noExtension() {
        assertThat(FileUtils.getExtension("trackname")).isEmpty()
        assertThat(FileUtils.getExtension("trackname.")).isEmpty()
    }

    @Test
    fun isAudioFile_recognizesSupportedAudioExtensions() {
        assertThat(FileUtils.isAudioFile("song.mp3")).isTrue()
        assertThat(FileUtils.isAudioFile("song.flac")).isTrue()
        assertThat(FileUtils.isAudioFile("song.wav")).isTrue()
        assertThat(FileUtils.isAudioFile("song.m4a")).isTrue()
        assertThat(FileUtils.isAudioFile("song.ogg")).isTrue()
        assertThat(FileUtils.isAudioFile("song.opus")).isTrue()
        assertThat(FileUtils.isAudioFile("song.txt")).isFalse()
    }

    @Test
    fun isLyricsFile_recognizesLrc() {
        assertThat(FileUtils.isLyricsFile("lyrics.lrc")).isTrue()
        assertThat(FileUtils.isLyricsFile("lyrics.LRC")).isTrue()
        assertThat(FileUtils.isLyricsFile("lyrics.txt")).isFalse()
    }
}
