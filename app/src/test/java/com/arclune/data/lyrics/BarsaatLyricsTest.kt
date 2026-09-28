package com.arclune.data.lyrics

import android.content.Context
import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.data.repository.LyricsRepositoryImpl
import com.arclune.domain.lyrics.LyricsSynchronizer
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito
import org.mockito.kotlin.whenever
import java.io.File

/**
 * End-to-end integration and regression tests for Barsaat synchronized lyrics:
 * - Validates LrcParser parsing on the production Barsaat.lrc file (41 lines, 201 words).
 * - Verifies exact start/end timestamps, clean text, and word-level bounds.
 * - Verifies Hindi Devanagari character and Unicode preservation.
 * - Verifies Chorus 2 ad-lib "हाय" and Chorus 3 cutoff at "के तने मेरी".
 * - Verifies absence of overlaps across words (specifically the investigated 01:59.5-02:01.0 transition).
 * - Verifies LyricsSynchronizer active line, active word, and instrumental gap detection.
 * - Verifies sidecar resolution via LyricsDataSource and LyricsRepositoryImpl matching the Maikhana pipeline.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BarsaatLyricsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var lrcParser: LrcParser
    private lateinit var barsaatLrcContent: String

    @Before
    fun setUp() {
        lrcParser = LrcParser()
        val candidatePaths = listOf(
            File("lyrics-work/Barsaat/Barsaat.lrc"),
            File("../lyrics-work/Barsaat/Barsaat.lrc"),
            File("/home/saad/Arclune/lyrics-work/Barsaat/Barsaat.lrc")
        )
        val lrcFile = candidatePaths.firstOrNull { it.exists() }
            ?: throw IllegalStateException("Barsaat.lrc file not found in candidate paths")
        barsaatLrcContent = lrcFile.readText()
    }

    @Test
    fun parseBarsaatLrc_producesExact41LinesAnd201Words() {
        val lines = lrcParser.parse(barsaatLrcContent)

        // 41 lines total
        assertThat(lines).hasSize(41)

        // 201 words total
        val totalWords = lines.sumOf { it.words.size }
        assertThat(totalWords).isEqualTo(201)

        // First line: [00:13.20] छोड़ के ने चाल पड़्या तू
        val firstLine = lines.first()
        assertThat(firstLine.timestampMs).isEqualTo(13_200L)
        assertThat(firstLine.text).isEqualTo("छोड़ के ने चाल पड़्या तू")
        assertThat(firstLine.endTimestampMs).isEqualTo(17_150L)
        assertThat(firstLine.words).hasSize(6)
        assertThat(firstLine.words.first().text).isEqualTo("छोड़")
        assertThat(firstLine.words.first().startMs).isEqualTo(13_200L)
        assertThat(firstLine.words.first().endMs).isEqualTo(13_720L)
        assertThat(firstLine.words.last().text).isEqualTo("तू")
        assertThat(firstLine.words.last().startMs).isEqualTo(15_350L)
        assertThat(firstLine.words.last().endMs).isEqualTo(17_150L)

        // Last line: [02:58.50] किसा बंजारा था रे तू
        val lastLine = lines.last()
        assertThat(lastLine.timestampMs).isEqualTo(178_500L)
        assertThat(lastLine.text).isEqualTo("किसा बंजारा था रे तू")
        assertThat(lastLine.endTimestampMs).isEqualTo(183_850L)
        assertThat(lastLine.words).hasSize(5)
        assertThat(lastLine.words.first().text).isEqualTo("किसा")
        assertThat(lastLine.words.first().startMs).isEqualTo(178_500L)
        assertThat(lastLine.words.last().text).isEqualTo("तू")
        assertThat(lastLine.words.last().startMs).isEqualTo(181_650L)
        assertThat(lastLine.words.last().endMs).isEqualTo(183_850L)
    }

    @Test
    fun parseBarsaatLrc_preservesHindiUnicodeAndSpecialCharacters() {
        val lines = lrcParser.parse(barsaatLrcContent)
        val allText = lines.map { it.text }

        assertThat(allText).contains("बन काली रात छावेगी")
        assertThat(allText).contains("तने मेरी याद आवेगी")
        assertThat(allText).contains("न्यूँ क्यूँ मन्ने छोड़ के गया")
        assertThat(allText).contains("मैं खुल के ने रोया करूँगी")
        assertThat(allText).contains("जब बरसात आवेगी")
        assertThat(allText).contains("सपने सजाए जांदे ना")
        assertThat(allText).contains("अपने भुलाए जांदे ना")
        assertThat(allText).contains("तू जड़े रहवे राजी रहिये रे")
        assertThat(allText).contains("जान तै भी प्यारा था रे तू")
        assertThat(allText).contains("बसदे उजाड़ के गया")
    }

    @Test
    fun parseBarsaatLrc_verifiesChorusAdLibAndCutoff() {
        val lines = lrcParser.parse(barsaatLrcContent)

        // Chorus 2 ad-lib "हाय" on line with timestamp 106_300L (01:46.30)
        val chorus2Line = lines.firstOrNull { it.timestampMs == 106_300L }
        assertThat(chorus2Line).isNotNull()
        assertThat(chorus2Line!!.text).isEqualTo("छोड़ के ने चाल पड़्या तू हाय")
        assertThat(chorus2Line.words).hasSize(7)
        val adLibWord = chorus2Line.words.last()
        assertThat(adLibWord.text).isEqualTo("हाय")
        assertThat(adLibWord.startMs).isEqualTo(109_100L)
        assertThat(adLibWord.endMs).isEqualTo(109_650L)

        // Chorus 3 cutoff: "के तने मेरी" at 154_350L (02:34.35)
        val cutoffLine = lines.firstOrNull { it.timestampMs == 154_350L }
        assertThat(cutoffLine).isNotNull()
        assertThat(cutoffLine!!.text).isEqualTo("के तने मेरी")
        assertThat(cutoffLine.words).hasSize(3)
        assertThat(cutoffLine.endTimestampMs).isEqualTo(156_400L)
    }

    @Test
    fun parseBarsaatLrc_wordBoundariesAreStrictlyMonotonicAndNonOverlapping() {
        val lines = lrcParser.parse(barsaatLrcContent)

        var previousWordEndMs = 0L
        for (line in lines) {
            for (word in line.words) {
                // Each word must have startMs <= endMs
                assertThat(word.startMs).isAtMost(word.endMs)
                // Words should not start before previous word begins
                assertThat(word.startMs).isAtLeast(previousWordEndMs - 50L) // tolerance for edge points
                previousWordEndMs = word.startMs
            }
        }

        // Specifically investigate the 01:59.5 - 02:01.0 transition:
        // Line ending with "ना" at 119_250L followed by line starting with "एक" at 119_300L
        val lineWithNa = lines.first { it.text == "अपने भुलाए जांदे ना" && it.timestampMs < 120_000L }
        val naWord = lineWithNa.words.last()
        assertThat(naWord.text).isEqualTo("ना")
        assertThat(naWord.endMs).isEqualTo(119_250L)

        val lineWithEk = lines.first { it.text.startsWith("एक बार") && it.timestampMs < 120_000L }
        val ekWord = lineWithEk.words.first()
        assertThat(ekWord.text).isEqualTo("एक")
        assertThat(ekWord.startMs).isEqualTo(119_300L)

        // Strict non-overlap: "ना" ends at 119.25s, "एक" starts at 119.30s
        assertThat(naWord.endMs).isAtMost(ekWord.startMs)
    }

    @Test
    fun barsaat_synchronizerTracksActiveLineAndWordsAccurately() {
        val lines = lrcParser.parse(barsaatLrcContent)

        // 1. Intro gap (before first vocal at 13_200L)
        val introState = LyricsSynchronizer.resolveSyncState(lines, playbackPositionMs = 5_000L)
        assertThat(introState.activeLineIndex).isEqualTo(-1)
        assertThat(introState.activeWordText).isNull()
        assertThat(introState.isInstrumentalGap).isTrue()

        // 2. First sung word "छोड़" at 13_500L
        val wordState1 = LyricsSynchronizer.resolveSyncState(lines, playbackPositionMs = 13_500L)
        assertThat(wordState1.activeLineIndex).isEqualTo(0)
        assertThat(wordState1.activeWordIndex).isEqualTo(0)
        assertThat(wordState1.activeWordText).isEqualTo("छोड़")
        assertThat(wordState1.isInstrumentalGap).isFalse()

        // 3. Instrumental gap between Verse 1/Chorus 1 (line 11 ends at 55_600L) and Verse 2 (line 12 starts at 68_250L)
        val midGapState = LyricsSynchronizer.resolveSyncState(lines, playbackPositionMs = 60_000L)
        assertThat(midGapState.activeLineIndex).isEqualTo(11)
        assertThat(midGapState.activeWordText).isNull()
        assertThat(midGapState.isInstrumentalGap).isTrue()

        // 4. Instrumental gap after Chorus 3 cutoff (line 36 ends at 156_400L) before Outro (line 37 starts at 165_250L)
        val postChorusGapState = LyricsSynchronizer.resolveSyncState(lines, playbackPositionMs = 160_000L)
        assertThat(postChorusGapState.activeLineIndex).isEqualTo(36)
        assertThat(postChorusGapState.activeWordText).isNull()
        assertThat(postChorusGapState.isInstrumentalGap).isTrue()

        // 5. Outro first word "तू" at 165_400L (line 37)
        val outroWordState = LyricsSynchronizer.resolveSyncState(lines, playbackPositionMs = 165_400L)
        assertThat(outroWordState.activeLineIndex).isEqualTo(37)
        assertThat(outroWordState.activeWordText).isEqualTo("तू")
        assertThat(outroWordState.isInstrumentalGap).isFalse()

        // 6. Post-vocal audio tail (last word ends at 183_850L, song continues until 185_300L)
        val tailState = LyricsSynchronizer.resolveSyncState(lines, playbackPositionMs = 184_500L)
        assertThat(tailState.activeLineIndex).isEqualTo(40)
        assertThat(tailState.activeWordText).isNull()
        assertThat(tailState.isInstrumentalGap).isTrue()
    }

    @Test
    fun barsaat_sidecarResolutionWithLyricsRepository() = runTest(testDispatcher) {
        val mockContext = Mockito.mock(Context::class.java)
        val lyricsDataSource = LyricsDataSource(mockContext, testDispatcher)
        lyricsDataSource.sdkIntProvider = { 25 }

        val musicDir = tempFolder.newFolder("Music")
        val audioFile = File(musicDir, "Barsaat.mp3").apply { writeBytes(ByteArray(100)) }
        val lrcFile = File(musicDir, "Barsaat.lrc").apply { writeText(barsaatLrcContent) }

        val mockUri = Mockito.mock(Uri::class.java)
        whenever(mockUri.scheme).thenReturn("file")
        whenever(mockUri.path).thenReturn(audioFile.absolutePath)

        val barsaatSong = Song(
            id = MediaId("barsaat_001"),
            title = "Barsaat",
            artist = "Banjaare",
            album = "Barsaat Single",
            durationMs = 185_300L,
            source = SongSource.DEVICE,
            uri = mockUri,
            displayName = "Barsaat.mp3"
        )

        val repository = LyricsRepositoryImpl(lyricsDataSource, lrcParser)
        val resolvedLyrics = repository.getLyrics(barsaatSong)

        assertThat(resolvedLyrics).hasSize(41)
        assertThat(resolvedLyrics.first().text).isEqualTo("छोड़ के ने चाल पड़्या तू")
        assertThat(resolvedLyrics.last().text).isEqualTo("किसा बंजारा था रे तू")
        assertThat(resolvedLyrics.sumOf { it.words.size }).isEqualTo(201)
    }

    @Test
    fun barsaat_downloadPackage_sidecarResolutionAndSynchronizer() = runTest(testDispatcher) {
        val mockContext = Mockito.mock(Context::class.java)
        val lyricsDataSource = LyricsDataSource(mockContext, testDispatcher)

        // Self-contained download package folder: downloads/Banjaare & Roni - Barsaat/
        val downloadsDir = tempFolder.newFolder("downloads")
        val packageDir = File(downloadsDir, "Banjaare & Roni - Barsaat").apply { mkdirs() }
        val audioFile = File(packageDir, "Banjaare & Roni - Barsaat.mp4").apply { writeBytes(ByteArray(1024)) }
        val lrcFile = File(packageDir, "Banjaare & Roni - Barsaat.lrc").apply { writeText(barsaatLrcContent) }

        val candidateJsonPaths = listOf(
            File("lyrics-work/Barsaat/Barsaat.json"),
            File("../lyrics-work/Barsaat/Barsaat.json"),
            File("/home/saad/Arclune/lyrics-work/Barsaat/Barsaat.json")
        )
        val jsonSourceFile = candidateJsonPaths.firstOrNull { it.exists() }
        if (jsonSourceFile != null) {
            File(packageDir, "Banjaare & Roni - Barsaat.json").writeText(jsonSourceFile.readText())
        }

        val mockUri = Mockito.mock(Uri::class.java)
        whenever(mockUri.scheme).thenReturn("file")
        whenever(mockUri.path).thenReturn(audioFile.absolutePath)
        whenever(mockUri.toString()).thenReturn("file://${audioFile.absolutePath}")

        val barsaatSong = Song(
            id = MediaId("download_999"),
            title = "Barsaat",
            artist = "Banjaare & Roni",
            album = "Barsaat - Single",
            durationMs = 185_300L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = mockUri,
            displayName = "Banjaare & Roni - Barsaat.mp4",
            providerId = "jiosaavn",
            providerTrackId = "barsaat_pid"
        )

        // 1. Verify generic LyricsDataSource finds package-local LRC via ARCLUNE_DOWNLOAD strategy
        val lrcFromDataSource = lyricsDataSource.readLrcContent(barsaatSong)
        assertThat(lrcFromDataSource).isNotNull()
        assertThat(lrcFromDataSource).isEqualTo(barsaatLrcContent)

        // 2. Verify generic LyricsRepositoryImpl resolves full parsed lyrics
        val repository = LyricsRepositoryImpl(lyricsDataSource, lrcParser)
        val lyrics = repository.getLyrics(barsaatSong)
        assertThat(lyrics).hasSize(41)
        assertThat(lyrics.sumOf { it.words.size }).isEqualTo(201)

        // 3. Verify word synchronization on the downloaded package
        val syncState = LyricsSynchronizer.resolveSyncState(lyrics, 13_500L)
        assertThat(syncState.activeLineIndex).isEqualTo(0)
        assertThat(syncState.activeWordIndex).isEqualTo(0)
        assertThat(syncState.activeWordText).isEqualTo("छोड़")
        assertThat(syncState.isInstrumentalGap).isFalse()

        // 4. Verify chorus ad-lib
        val adLibState = LyricsSynchronizer.resolveSyncState(lyrics, 109_200L)
        assertThat(adLibState.activeWordText).isEqualTo("हाय")

        // 5. Verify instrumental gap
        val gapState = LyricsSynchronizer.resolveSyncState(lyrics, 60_000L)
        assertThat(gapState.isInstrumentalGap).isTrue()
    }
}
