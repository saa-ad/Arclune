package com.arclune.data.lyrics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Deterministic tests for [TtmlLyricsParser].
 *
 * Word/syllable fixtures are verbatim excerpts of real observed AMLL TTML
 * payloads (Apple-Music-derived, CC0): Blinding Lights / The Weeknd
 * (word timing + translation spans) and ME! / Taylor Swift (syllable
 * splits). Permutation fixtures (line mode, malformed, bad stamps) are
 * derived from the same observed shape and labeled as such.
 */
class TtmlLyricsParserTest {

    private val parser = TtmlLyricsParser()

    private fun wrapTtml(
        body: String,
        timing: String = "Word",
        dur: String = "3:14.571"
    ): String = "<tt xmlns=\"http://www.w3.org/ns/ttml\" " +
        "xmlns:itunes=\"http://music.apple.com/lyric-ttml-internal\" " +
        "xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\" itunes:timing=\"$timing\">" +
        "<head><metadata></metadata></head>" +
        "<body dur=\"$dur\"><div begin=\"0.115\" end=\"$dur\">$body</div></body></tt>"

    // Verbatim excerpt: Blinding Lights L1+L2 (real observed payload).
    private val blindingExcerpt =
        "<p begin=\"27.173\" end=\"28.516\" itunes:key=\"L1\" ttm:agent=\"v1\">" +
            "<span begin=\"27.173\" end=\"27.407\">I&apos;ve</span> " +
            "<span begin=\"27.407\" end=\"27.510\">been</span> " +
            "<span begin=\"27.510\" end=\"27.899\">tryna</span> " +
            "<span begin=\"27.899\" end=\"28.516\">call</span>" +
            "<span ttm:role=\"x-translation\" xml:lang=\"zh-CN\">我一直心存向往</span></p>" +
            "<p begin=\"29.988\" end=\"32.075\" itunes:key=\"L2\" ttm:agent=\"v1\">" +
            "<span begin=\"29.988\" end=\"30.117\">I&apos;ve</span> " +
            "<span begin=\"30.117\" end=\"30.236\">been</span> " +
            "<span begin=\"30.236\" end=\"30.492\">on</span> " +
            "<span begin=\"30.492\" end=\"30.663\">my</span> " +
            "<span begin=\"30.663\" end=\"30.927\">own</span> " +
            "<span begin=\"30.927\" end=\"31.166\">for</span> " +
            "<span begin=\"31.166\" end=\"31.529\">long</span> " +
            "<span begin=\"31.529\" end=\"32.075\">enough</span>" +
            "<span ttm:role=\"x-translation\" xml:lang=\"zh-CN\">孤单一人已很久</span></p>"

    // Verbatim excerpt: ME! L1 with syllable splits (real observed payload).
    private val syllableExcerpt =
        "<p begin=\"0.115\" end=\"2.813\" itunes:key=\"L1\" ttm:agent=\"v1\">" +
            "<span begin=\"0.115\" end=\"0.237\">I</span> " +
            "<span begin=\"0.277\" end=\"0.594\">promise</span> " +
            "<span begin=\"0.594\" end=\"0.768\">that</span> " +
            "<span begin=\"0.768\" end=\"0.931\">you&apos;ll</span> " +
            "<span begin=\"0.968\" end=\"1.118\">ne</span>" +
            "<span begin=\"1.118\" end=\"1.268\">ver</span> " +
            "<span begin=\"1.268\" end=\"1.482\">find</span> " +
            "<span begin=\"1.482\" end=\"1.604\">a</span>" +
            "<span begin=\"1.604\" end=\"1.766\">no</span>" +
            "<span begin=\"1.766\" end=\"1.946\">ther</span> " +
            "<span begin=\"1.946\" end=\"2.200\">like</span> " +
            "<span begin=\"2.290\" end=\"2.813\">me</span>" +
            "<span ttm:role=\"x-translation\" xml:lang=\"zh-CN\">我保证你再也找不到像我这样的人</span></p>"

    @Test
    fun parse_wordTtml_preservesWordTimingsAndSkipsTranslations() {
        val result = parser.parse(wrapTtml(blindingExcerpt))

        assertThat(result.timingMode).isEqualTo(TtmlLyricsParser.TimingMode.WORD)
        assertThat(result.durationMs).isEqualTo(194_571L)
        assertThat(result.lines).hasSize(2)

        val first = result.lines[0]
        assertThat(first.timeMs).isEqualTo(27_173L)
        // Translation span must never leak into text or words.
        assertThat(first.text).isEqualTo("I've been tryna call")
        assertThat(first.words.map { it.text })
            .containsExactly("I've", "been", "tryna", "call")
        assertThat(first.words[0].startOffsetMs).isEqualTo(27_173L)
        assertThat(first.words[0].durationMs).isEqualTo(234L)
        assertThat(first.words[3].startOffsetMs).isEqualTo(27_899L)

        val second = result.lines[1]
        assertThat(second.timeMs).isEqualTo(29_988L)
        assertThat(second.text).isEqualTo("I've been on my own for long enough")
        assertThat(second.words).hasSize(8)
    }

    @Test
    fun parse_syllableSplits_keepOwnTimestampsAndGlueText() {
        val result = parser.parse(wrapTtml(syllableExcerpt))

        assertThat(result.lines).hasSize(1)
        val line = result.lines[0]
        // Syllables glue in display text: "never", "another".
        assertThat(line.text).isEqualTo("I promise that you'll never find another like me")
        // Every syllable keeps its own timestamp — nothing flattened.
        val starts = line.words.map { it.startOffsetMs }
        assertThat(starts).containsAtLeast(968L, 1_118L, 1_604L, 1_766L)
        val ne = line.words.first { it.startOffsetMs == 968L }
        assertThat(ne.text).isEqualTo("ne")
        assertThat(ne.durationMs).isEqualTo(150L)
        // Word order is monotonic.
        for (i in 1 until line.words.size) {
            assertThat(line.words[i].startOffsetMs)
                .isAtLeast(line.words[i - 1].startOffsetMs)
        }
    }

    @Test
    fun parse_lineTimingMode_returnsLineSyncWithoutWords() {
        val ttml = wrapTtml(
            "<p begin=\"10.000\" end=\"12.000\">Hello world</p>" +
                "<p begin=\"13.500\" end=\"15.000\">Second line</p>",
            timing = "Line",
            dur = "2:00.000"
        )
        val result = parser.parse(ttml)

        assertThat(result.timingMode).isEqualTo(TtmlLyricsParser.TimingMode.LINE)
        assertThat(result.durationMs).isEqualTo(120_000L)
        assertThat(result.lines).hasSize(2)
        assertThat(result.lines[0].text).isEqualTo("Hello world")
        assertThat(result.lines[0].words).isEmpty()
        assertThat(result.lines[1].timeMs).isEqualTo(13_500L)
    }

    @Test
    fun parse_minuteSecondBodyDuration_parsesCorrectly() {
        val result = parser.parse(wrapTtml(blindingExcerpt, dur = "3:05.800"))
        assertThat(result.durationMs).isEqualTo(185_800L)
    }

    @Test
    fun parseTtmlTime_acceptsSecondsAndMinuteSeconds_rejectsGarbage() {
        assertThat(TtmlLyricsParser.parseTtmlTime("27.173")).isEqualTo(27_173L)
        assertThat(TtmlLyricsParser.parseTtmlTime("0.115")).isEqualTo(115L)
        assertThat(TtmlLyricsParser.parseTtmlTime("3:14.571")).isEqualTo(194_571L)
        assertThat(TtmlLyricsParser.parseTtmlTime("01:02")).isEqualTo(62_000L)
        assertThat(TtmlLyricsParser.parseTtmlTime(null)).isNull()
        assertThat(TtmlLyricsParser.parseTtmlTime("")).isNull()
        assertThat(TtmlLyricsParser.parseTtmlTime("abc")).isNull()
        assertThat(TtmlLyricsParser.parseTtmlTime("12:99.999")).isNull()
        assertThat(TtmlLyricsParser.parseTtmlTime("[00:12.34]")).isNull()
    }

    @Test
    fun parse_malformedXml_returnsEmptyRatherThanThrowing() {
        assertThat(parser.parse(null).lines).isEmpty()
        assertThat(parser.parse("").lines).isEmpty()
        assertThat(parser.parse("plain text, not xml").lines).isEmpty()
        assertThat(parser.parse("<tt><p begin=\"1.0\">unclosed").lines).isEmpty()
        assertThat(parser.parse("<html><body>wrong root</body></html>").lines).isEmpty()
    }

    @Test
    fun parse_doctypePayload_rejectedByXxeHardening() {
        val evil = "<?xml version=\"1.0\"?><!DOCTYPE tt [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]>" +
            "<tt xmlns=\"http://www.w3.org/ns/ttml\"><body><div>" +
            "<p begin=\"1.0\" end=\"2.0\"><span begin=\"1.0\" end=\"2.0\">&xxe;</span></p>" +
            "</div></body></tt>"
        assertThat(parser.parse(evil).lines).isEmpty()
    }

    @Test
    fun parse_paragraphWithoutBegin_isSkipped_survivingLinesKept() {
        val ttml = wrapTtml(
            "<p end=\"2.000\"><span begin=\"1.000\" end=\"2.000\">lost</span></p>" + blindingExcerpt
        )
        val result = parser.parse(ttml)
        assertThat(result.lines).hasSize(2)
        assertThat(result.lines[0].text).isEqualTo("I've been tryna call")
    }

    @Test
    fun parse_wordWithoutBeginOrEnd_skippedOrZeroDuration() {
        val ttml = wrapTtml(
            "<p begin=\"1.000\" end=\"4.000\">" +
                "<span>untimed</span> " +
                "<span begin=\"1.000\" end=\"2.000\">timed</span> " +
                "<span begin=\"3.000\">noend</span></p>"
        )
        val result = parser.parse(ttml)
        assertThat(result.lines).hasSize(1)
        val words = result.lines[0].words
        assertThat(words.map { it.text }).containsExactly("timed", "noend")
        assertThat(words[0].durationMs).isEqualTo(1_000L)
        assertThat(words[1].durationMs).isEqualTo(0L)
    }
}
