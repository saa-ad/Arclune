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
 * - Trims and normalizes whitespace
 * - Performs Unicode canonical decomposition (NFD) and strips non-spacing marks (diacritics)
 * - Converts to lower-case (locale-independent)
 * - Normalizes punctuation and separator symbols into token boundaries
 * - Extracts clean token list
 */
@Singleton
class SearchQueryNormalizer @Inject constructor() {

    fun normalize(rawQuery: String?): NormalizedQuery {
        if (rawQuery.isNullOrBlank()) {
            return NormalizedQuery(raw = rawQuery ?: "", text = "", tokens = emptyList())
        }

        val cleaned = normalizeString(rawQuery)
        val tokens = cleaned.split(" ").filter { it.isNotBlank() }

        return NormalizedQuery(
            raw = rawQuery,
            text = tokens.joinToString(" "),
            tokens = tokens
        )
    }

    companion object {
        private val PUNCTUATION_REGEX = Regex("[!\"#$%&'()*+,\\-./:;<=>?@\\[\\]^_`{|}~]+")
        private val WHITESPACE_REGEX = Regex("\\s+")
        // Hoisted: normalizeString runs per query token AND per result field
        // (dedupe compares every pair), so compiling this per call was pure GC churn.
        private val DIACRITICS_REGEX = Regex("\\p{M}+")

        /**
         * Pure string normalization used across queries and result metadata.
         */
        fun normalizeString(input: String?): String {
            if (input.isNullOrBlank()) return ""
            // 1. Unicode decomposition + strip diacritics
            val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
            val stripped = decomposed.replace(DIACRITICS_REGEX, "")

            // 2. Lowercase
            val lower = stripped.lowercase(Locale.ROOT)

            // 3. Replace punctuation/separators with whitespace
            val noPunct = lower.replace(PUNCTUATION_REGEX, " ")

            // 4. Collapse multiple whitespace and trim
            return noPunct.replace(WHITESPACE_REGEX, " ").trim()
        }
    }
}
