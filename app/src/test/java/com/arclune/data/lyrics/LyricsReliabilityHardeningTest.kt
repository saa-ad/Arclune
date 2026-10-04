package com.arclune.data.lyrics

import android.content.Context
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner

/**
 * Phase 1.4 (Lyrics reliability hardening) regression tests.
 *
 * Each test pins a trustworthiness invariant from the phase standard
 * (correct > available): untimed words never fabricate word-sync, and
 * bundled matches respect artist evidence.
 *
 * ViewModel staleness guards and exact-ID provider gating are covered in
 * the worktree by sibling test files that exercise not-yet-committed
 * pipeline code; they join this suite when that code lands.
 */
@RunWith(RobolectricTestRunner::class)
class LyricsReliabilityHardeningTest {

    // ── Honest word timings ──────────────────────────────────────────────────

    @Test
    fun jsonParser_untimedWords_droppedLineStaysLineOnly() {
        val parser = JsonLyricsParser()
        val content = """
            {"lines": [
                {"text": "Timed line", "startMs": 1000, "words": [
                    {"text": "Timed", "startMs": 1000, "endMs": 1500}
                ]},
                {"text": "Untimed line", "startMs": 5000, "words": [
                    {"text": "NoTiming"}
                ]}
            ]}
        """.trimIndent()

        val lines = parser.parse(content)

        assertThat(lines).hasSize(2)
        assertThat(lines[0].words).hasSize(1)
        assertThat(lines[0].words.first().startOffsetMs).isEqualTo(1000L)
        // No timing evidence -> no words -> honest line-only, content kept.
        assertThat(lines[1].words).isEmpty()
        assertThat(lines[1].text).isEqualTo("Untimed line")
    }

    @Test
    fun jsonParser_fullyTimedWords_preserved() {
        val parser = JsonLyricsParser()
        val content = """
            {"lines": [
                {"text": "Hello world", "startMs": 2000, "words": [
                    {"text": "Hello", "startMs": 2000, "endMs": 2500},
                    {"text": "world", "startMs": 2500, "endMs": 3000}
                ]}
            ]}
        """.trimIndent()

        val lines = parser.parse(content)

        assertThat(lines).hasSize(1)
        assertThat(lines.first().words.map { it.text })
            .containsExactly("Hello", "world")
    }

    // ── Bundled artist consistency ───────────────────────────────────────────

    private fun bundledResolverForTests(): BundledLyricsResolver {
        val context = Mockito.mock(Context::class.java)
        return BundledLyricsResolver(context)
    }

    @Test
    fun bundledArtistGate_matchingArtist_accepts() {
        val resolver = bundledResolverForTests()
        val lrc = "[ti:Maikhana]\n[ar:Aric]\n[00:18.06] line\n"

        assertThat(resolver.artistMatchesFile(lrc, "Aric")).isTrue()
    }

    @Test
    fun bundledArtistGate_otherArtist_rejects() {
        val resolver = bundledResolverForTests()
        val lrc = "[ti:Barsaat]\n[ar:Banjaare]\n[00:13.20] line\n"

        assertThat(resolver.artistMatchesFile(lrc, "DJ Remix")).isFalse()
    }

    @Test
    fun bundledArtistGate_unknownArtistOrNoTag_accepts() {
        val resolver = bundledResolverForTests()
        val tagged = "[ar:Banjaare]\n[00:13.20] line\n"
        val untagged = "[00:13.20] line\n"

        assertThat(resolver.artistMatchesFile(tagged, "")).isTrue()
        assertThat(resolver.artistMatchesFile(tagged, "Unknown Artist")).isTrue()
        assertThat(resolver.artistMatchesFile(untagged, "Anyone")).isTrue()
        assertThat(resolver.artistMatchesFile(null, "Anyone")).isTrue()
    }
}
