package com.arclune.data.lyrics

import com.arclune.domain.model.LyricsState
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalLyricsProviderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val jsonParser = JsonLyricsParser()
    private val enhancedLrcParser = EnhancedLrcParser()
    private val provider = LocalLyricsProvider(jsonParser, enhancedLrcParser)

    @Test
    fun resolveLyrics_jsonTakesPrecedenceOverLrc() {
        val baseFile = tempFolder.newFile("song.mp3")
        val basePath = baseFile.absolutePath.substringBeforeLast(".")

        val jsonFile = File("$basePath.json")
        jsonFile.writeText(
            """
            {
              "lines": [
                {
                  "text": "JSON Syllables",
                  "startMs": 1000,
                  "words": [
                    { "text": "JSON", "startMs": 1000, "endMs": 1500 }
                  ]
                }
              ]
            }
            """.trimIndent()
        )

        val lrcFile = File("$basePath.lrc")
        lrcFile.writeText("[00:01.00] LRC Line")

        val state = provider.resolveLyrics(baseFile)
        assertThat(state).isInstanceOf(LyricsState.Synced::class.java)

        val synced = state as LyricsState.Synced
        assertThat(synced.lines).hasSize(1)
        assertThat(synced.lines[0].text).isEqualTo("JSON Syllables")
        assertThat(synced.hasWordLevelSync).isTrue()
    }

    @Test
    fun resolveLyrics_fallbackToLrcWhenJsonAbsent() {
        val baseFile = tempFolder.newFile("track2.flac")
        val basePath = baseFile.absolutePath.substringBeforeLast(".")

        val lrcFile = File("$basePath.lrc")
        lrcFile.writeText("[00:05.00] LRC Only Line")

        val state = provider.resolveLyrics(baseFile)
        assertThat(state).isInstanceOf(LyricsState.Synced::class.java)

        val synced = state as LyricsState.Synced
        assertThat(synced.lines).hasSize(1)
        assertThat(synced.lines[0].text).isEqualTo("LRC Only Line")
        assertThat(synced.lines[0].timeMs).isEqualTo(5000L)
    }

    @Test
    fun resolveLyrics_fallbackToLrcWhenJsonMalformed() {
        val baseFile = tempFolder.newFile("track3.mp3")
        val basePath = baseFile.absolutePath.substringBeforeLast(".")

        val jsonFile = File("$basePath.json")
        jsonFile.writeText("{ invalid json")

        val lrcFile = File("$basePath.lrc")
        lrcFile.writeText("[00:08.00] Valid LRC Fallback")

        val state = provider.resolveLyrics(baseFile)
        assertThat(state).isInstanceOf(LyricsState.Synced::class.java)

        val synced = state as LyricsState.Synced
        assertThat(synced.lines[0].text).isEqualTo("Valid LRC Fallback")
    }

    @Test
    fun resolveLyrics_returnsNotFoundWhenNeitherExists() {
        val nonExistentPath = File(tempFolder.root, "does_not_exist.mp3").absolutePath

        val state = provider.resolveLyrics(nonExistentPath)
        assertThat(state).isEqualTo(LyricsState.NotFound)
    }
}
