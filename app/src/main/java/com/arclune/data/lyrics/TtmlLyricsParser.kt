package com.arclune.data.lyrics

import com.arclune.domain.model.LyricWord
import com.arclune.domain.model.SyncedLine
import javax.inject.Inject
import javax.inject.Singleton
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * Provider-specific parser for Apple-Music-ecosystem TTML lyrics (W3C Timed
 * Text Markup Language with the `itunes:timing` extension).
 *
 * Observed real-world shape (AMLL TTML DB, Apple-Music-derived, CC0):
 *
 * ```xml
 * <tt ... itunes:timing="Word">
 *   <body dur="3:14.571">
 *     <div begin="27.173" end="3:14.571">
 *       <p begin="27.173" end="28.516" itunes:key="L1" ttm:agent="v1">
 *         <span begin="27.173" end="27.407">I&apos;ve</span> <span ...>been</span>...
 *         <span ttm:role="x-translation" xml:lang="zh-CN">...</span>
 *       </p>
 *     </div>
 *   </body>
 * </tt>
 * ```
 *
 * Sync classification ground truth (never inferred from tag names alone):
 * - `itunes:timing="Word"` AND at least one `<p>` carrying timed `<span>`
 *   children with valid begin/end stamps -> genuine WORD sync.
 * - Timed `<p>` lines without timed spans -> LINE sync.
 * - Syllable splits (`ne`+`ver` as adjacent spans with an EMPTY separator)
 *   keep their own timestamps as distinct [LyricWord] entries and are glued
 *   in display text (`never`); word breaks (whitespace separator) join with
 *   a space. At NO point are word/syllable timestamps flattened into line
 *   timestamps.
 *
 * Only DIRECT child `<span>` elements carrying a `begin` attribute become
 * words. Nested untimed spans (translations, transliterations, ruby) are
 * skipped so they can never pollute timing or text.
 */
@Singleton
class TtmlLyricsParser @Inject constructor() {

    /** Timing mode declared by the TTML payload itself. */
    enum class TimingMode { WORD, LINE, UNKNOWN }

    data class ParsedTtml(
        val lines: List<SyncedLine>,
        /** Track duration from `<body dur="...">`, 0 when absent/unparsable. */
        val durationMs: Long = 0L,
        val timingMode: TimingMode = TimingMode.UNKNOWN
    )

    companion object {
        private val TTML_TIME_REGEX = Regex("""^(?:(\d+):)?(\d+(?:\.\d+)?)$""")

        /**
         * Parses `27.173` (seconds) or `3:14.571` (minutes:seconds) into
         * milliseconds. Returns null for anything else — malformed stamps
         * invalidate the enclosing word/line instead of being guessed.
         */
        fun parseTtmlTime(raw: String?): Long? {
            if (raw.isNullOrBlank()) return null
            val m = TTML_TIME_REGEX.matchEntire(raw.trim()) ?: return null
            val minutes = m.groupValues[1].toLongOrNull() ?: 0L
            val seconds = m.groupValues[2].toDoubleOrNull() ?: return null
            if (seconds < 0 || seconds >= 60.0) return null
            return (minutes * 60_000L + (seconds * 1000.0)).toLong().coerceAtLeast(0L)
        }
    }

    fun parse(ttmlContent: String?): ParsedTtml {
        if (ttmlContent.isNullOrBlank()) return ParsedTtml(emptyList())
        try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                // Harden against XXE: lyrics XML must never resolve externals.
                try {
                    setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                } catch (_: Exception) {
                }
                try {
                    setFeature("http://xml.org/sax/features/external-general-entities", false)
                } catch (_: Exception) {
                }
                try {
                    setFeature("http://xml.org/sax/features/external-parameter-entities", false)
                } catch (_: Exception) {
                }
                isXIncludeAware = false
                isExpandEntityReferences = false
            }
            val doc = factory.newDocumentBuilder()
                .parse(ttmlContent.byteInputStream(Charsets.UTF_8))
            val root = doc.documentElement ?: return ParsedTtml(emptyList())
            if (!root.localName.equals("tt", ignoreCase = true)) return ParsedTtml(emptyList())

            val timingMode = when (root.getAttribute("itunes:timing")?.trim()?.lowercase()) {
                "word" -> TimingMode.WORD
                "line" -> TimingMode.LINE
                else -> TimingMode.UNKNOWN
            }

            var durationMs = 0L
            val bodies = root.getElementsByTagNameNS("*", "body")
            if (bodies.length > 0) {
                durationMs = parseTtmlTime((bodies.item(0) as? Element)?.getAttribute("dur")) ?: 0L
            }

            val lines = mutableListOf<SyncedLine>()
            val paragraphs = root.getElementsByTagNameNS("*", "p")
            for (i in 0 until paragraphs.length) {
                val p = paragraphs.item(i) as? Element ?: continue
                val lineStart = parseTtmlTime(p.getAttribute("begin")) ?: continue
                val lineEnd = parseTtmlTime(p.getAttribute("end"))
                val pieces = parseTimedPieces(p)
                if (pieces.isNotEmpty()) {
                    val textBuilder = StringBuilder()
                    val words = mutableListOf<LyricWord>()
                    for ((index, piece) in pieces.withIndex()) {
                        if (index > 0 && !piece.gluedToPrevious) textBuilder.append(' ')
                        textBuilder.append(piece.text)
                        words.add(
                            LyricWord(
                                text = piece.text,
                                startOffsetMs = piece.startMs,
                                durationMs = piece.durationMs
                            )
                        )
                    }
                    val text = textBuilder.toString().replace(Regex("""\s+"""), " ").trim()
                    if (text.isEmpty()) continue
                    lines.add(SyncedLine(timeMs = lineStart, text = text, words = words, endMs = lineEnd))
                } else {
                    // Line-timed paragraph without word spans: keep the text,
                    // excluding nested translation/transliteration spans.
                    val text = directText(p).replace(Regex("""\s+"""), " ").trim()
                    if (text.isEmpty()) continue
                    lines.add(SyncedLine(timeMs = lineStart, text = text, words = emptyList(), endMs = lineEnd))
                }
            }
            lines.sortBy { it.timeMs }
            return ParsedTtml(lines = lines, durationMs = durationMs, timingMode = timingMode)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            return ParsedTtml(emptyList())
        }
    }

    private data class TimedPiece(
        val text: String,
        val startMs: Long,
        val durationMs: Long,
        /** True when the separator before this piece was empty (syllable split). */
        val gluedToPrevious: Boolean
    )

    /**
     * Direct timed `<span>` children become pieces. The separator text since
     * the previous timed span decides joining: an empty separator means a
     * syllable split inside one display word (`ne`+`ver` -> `never`);
     * whitespace (or anything else) starts a new display word. Untimed spans
     * (translations etc.) are skipped WITHOUT consuming the pending
     * separator, so `<span>call</span><span x-translation>..</span>` followed
     * by a new line never fuses across lines.
     */
    private fun parseTimedPieces(p: Element): List<TimedPiece> {
        val pieces = mutableListOf<TimedPiece>()
        val children = p.childNodes
        var pendingSeparator: String? = null
        for (i in 0 until children.length) {
            val node = children.item(i) ?: continue
            when (node.nodeType) {
                Node.TEXT_NODE -> {
                    pendingSeparator = (pendingSeparator ?: "") + (node.nodeValue ?: "")
                }
                Node.ELEMENT_NODE -> {
                    val el = node as? Element ?: continue
                    if (!el.localName.equals("span", ignoreCase = true)) continue
                    if (!el.hasAttribute("begin")) continue
                    val start = parseTtmlTime(el.getAttribute("begin")) ?: continue
                    val end = parseTtmlTime(el.getAttribute("end"))
                    val piece = el.textContent?.trim().orEmpty()
                    if (piece.isEmpty()) {
                        pendingSeparator = null
                        continue
                    }
                    val duration = if (end != null) maxOf(0L, end - start) else 0L
                    val separator = pendingSeparator
                    pendingSeparator = null
                    pieces.add(
                        TimedPiece(
                            text = piece,
                            startMs = start,
                            durationMs = duration,
                            // No text node at all between two spans (null) or an
                            // empty one both mean a syllable split: the spans
                            // were directly adjacent (`ne</span><span>ver`).
                            // Any whitespace/newline keeps the word break.
                            gluedToPrevious = pieces.isNotEmpty() &&
                                (separator == null || separator.isEmpty())
                        )
                    )
                }
            }
        }
        return pieces
    }

    /** Text of `<p>` excluding nested element spans (translations etc.). */
    private fun directText(p: Element): String {
        val sb = StringBuilder()
        val children = p.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i) ?: continue
            if (node.nodeType == Node.TEXT_NODE) sb.append(node.nodeValue ?: "")
        }
        return sb.toString()
    }
}
