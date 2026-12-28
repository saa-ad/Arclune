package com.arclune.domain.search

import java.text.Normalizer
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Normalized query representation with cleaned text and individual tokens.
 */
data class NormalizedQuery(
    val raw: String,
    val text: String,
    val tokens: List<String>
) {
    val isBlank: Boolean get() = tokens.isEmpty()
}

/**
 * Provider-neutral query normalizer for music catalog search.
 *
 * Normalizes user queries without destroying essential text:
 * - Performs Unicode NFKD/NFKC normalization and strips non-spacing marks (diacritics)
 * - Converts to lower-case (locale-independent)
 * - Normalizes ASCII and Unicode/CJK punctuation and separators into token boundaries
 * - Segments unspaced CJK runs cleanly while keeping Latin word tokenization identical
 */
@Singleton
class SearchQueryNormalizer @Inject constructor() {

    fun normalize(rawQuery: String?): NormalizedQuery {
        if (rawQuery.isNullOrBlank()) {
            return NormalizedQuery(raw = rawQuery ?: "", text = "", tokens = emptyList())
        }

        val cleaned = normalizeString(rawQuery)
        val tokens = tokenize(cleaned)

        return NormalizedQuery(
            raw = rawQuery,
            text = tokens.joinToString(" "),
            tokens = tokens
        )
    }

    companion object {
        // ASCII + Unicode/CJK punctuation, brackets, quotes, dashes, slashes, fullwidth symbols
        private val PUNCTUATION_REGEX = Regex(
            """[!"#$%&'()*+,\-./:;<=>?@\[\\\]^_`{|}~・·•…—–〜～、。，．！？：；（）【】「」『』《》〈〉〔〕＂＇]+"""
        )
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val DIACRITICS_REGEX = Regex("\\p{M}+")

        /**
         * Pure string normalization used across queries and result metadata.
         */
        fun normalizeString(input: String?): String {
            if (input.isNullOrBlank()) return ""
            // 1. Compatibility normalization (maps fullwidth Latin/digits to ASCII, preserves composition)
            val compat = Normalizer.normalize(input, Normalizer.Form.NFKC)
            // 2. Canonical decomposition + strip diacritics
            val decomposed = Normalizer.normalize(compat, Normalizer.Form.NFD)
            val stripped = decomposed.replace(DIACRITICS_REGEX, "")

            // 3. Lowercase
            val lower = stripped.lowercase(Locale.ROOT)

            // 4. Replace punctuation/separators with whitespace
            val noPunct = lower.replace(PUNCTUATION_REGEX, " ")

            // 5. Collapse multiple whitespace and trim
            return noPunct.replace(WHITESPACE_REGEX, " ").trim()
        }

        fun tokenize(normalizedText: String): List<String> {
            if (normalizedText.isBlank()) return emptyList()
            val rawTokens = normalizedText.split(" ").filter { it.isNotBlank() }
            if (rawTokens.none { containsCjk(it) }) {
                return rawTokens
            }
            val result = ArrayList<String>(rawTokens.size * 2)
            for (token in rawTokens) {
                if (!containsCjk(token)) {
                    result.add(token)
                } else {
                    segmentMixedCjkToken(token, result)
                }
            }
            return result
        }

        fun containsCjk(text: CharSequence): Boolean {
            for (i in 0 until text.length) {
                if (isCjkChar(text[i])) return true
            }
            return false
        }

        fun isCjkChar(ch: Char): Boolean {
            val block = Character.UnicodeBlock.of(ch)
            return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
                block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A ||
                block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_B ||
                block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS ||
                block == Character.UnicodeBlock.HIRAGANA ||
                block == Character.UnicodeBlock.KATAKANA ||
                block == Character.UnicodeBlock.KATAKANA_PHONETIC_EXTENSIONS ||
                block == Character.UnicodeBlock.HANGUL_SYLLABLES ||
                block == Character.UnicodeBlock.HANGUL_JAMO ||
                block == Character.UnicodeBlock.HANGUL_COMPATIBILITY_JAMO
        }

        private fun segmentMixedCjkToken(token: String, out: MutableList<String>) {
            val latinBuf = StringBuilder()
            val cjkBuf = StringBuilder()

            fun flushLatin() {
                if (latinBuf.isNotEmpty()) {
                    out.add(latinBuf.toString())
                    latinBuf.setLength(0)
                }
            }

            fun flushCjk() {
                if (cjkBuf.isEmpty()) return
                val run = cjkBuf.toString()
                if (run.length == 1) {
                    out.add(run)
                } else {
                    // Emit individual CJK characters so unspaced CJK queries match sub-phrases cleanly
                    for (i in 0 until run.length) {
                        out.add(run[i].toString())
                    }
                }
                cjkBuf.setLength(0)
            }

            for (i in 0 until token.length) {
                val ch = token[i]
                if (isCjkChar(ch)) {
                    flushLatin()
                    cjkBuf.append(ch)
                } else {
                    flushCjk()
                    latinBuf.append(ch)
                }
            }
            flushLatin()
            flushCjk()
        }
    }
}
