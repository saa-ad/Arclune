package com.arclune.domain.search

import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight, deterministic string similarity and edit-distance calculations.
 *
 * Designed for Android:
 * - O(min(n, m)) space complexity (single primitive array allocation)
 * - Strict length-based guardrails to prevent noisy short-token matches
 * - Normalized similarity ratio [0.0, 1.0]
 */
object StringSimilarity {

    /**
     * Compute standard Levenshtein distance between two strings with O(min(m, n)) space.
     */
    fun levenshteinDistance(s1: CharSequence, s2: CharSequence): Int {
        if (s1 == s2) return 0
        if (s1.isEmpty()) return s2.length
        if (s2.isEmpty()) return s1.length

        // Ensure s1 is shorter or equal to s2 to minimize array allocation
        val (shortStr, longStr) = if (s1.length <= s2.length) s1 to s2 else s2 to s1
        val m = shortStr.length
        val n = longStr.length

        var prev = IntArray(m + 1) { it }
        var curr = IntArray(m + 1)

        for (j in 1..n) {
            curr[0] = j
            val c2 = longStr[j - 1]
            for (i in 1..m) {
                val c1 = shortStr[i - 1]
                val cost = if (c1 == c2) 0 else 1
                curr[i] = min(
                    min(curr[i - 1] + 1, prev[i] + 1),
                    prev[i - 1] + cost
                )
            }
            val temp = prev
            prev = curr
            curr = temp
        }

        return prev[m]
    }

    /**
     * Normalized similarity ratio in [0.0, 1.0], where 1.0 is an exact match.
     */
    fun similarity(s1: String, s2: String): Double {
        if (s1 == s2) return 1.0
        val maxLen = max(s1.length, s2.length)
        if (maxLen == 0) return 1.0
        val dist = levenshteinDistance(s1, s2)
        return max(0.0, 1.0 - (dist.toDouble() / maxLen.toDouble()))
    }

    /**
     * Evaluates whether a query token fuzzily matches a metadata token.
     *
     * Safeguards:
     * - Tokens under 3 characters NEVER fuzzy match (exact only).
     * - Tokens of length 3-4 require same initial character, max 1 edit, similarity >= 0.75.
     * - Tokens of length 5-6 require max 1 edit (or 2 edits with similarity >= 0.75).
     * - Tokens of length >= 7 require max 2 edits, similarity >= 0.70.
     */
    fun isFuzzyMatch(queryToken: String, candidateToken: String): Boolean {
        if (queryToken == candidateToken) return true
        if (queryToken.isEmpty() || candidateToken.isEmpty()) return false

        val qLen = queryToken.length
        val cLen = candidateToken.length

        // 1. Guardrail: Short tokens (< 3 chars) cannot fuzzy match
        if (qLen < 3 || cLen < 3) return false

        // 2. Length difference guardrail: cannot differ by more than 2 characters
        val lenDiff = kotlin.math.abs(qLen - cLen)
        if (lenDiff > 2) return false

        val dist = levenshteinDistance(queryToken, candidateToken)
        val maxLen = max(qLen, cLen)
        val sim = 1.0 - (dist.toDouble() / maxLen.toDouble())

        return when {
            // Short words (3-4 chars, e.g. "tare" vs "taare"):
            // Require same starting character, max 1 edit distance, similarity >= 0.75
            qLen <= 4 -> {
                queryToken[0] == candidateToken[0] && dist <= 1 && sim >= 0.75
            }
            // Medium words (5-6 chars, e.g. "barsat" vs "barsaat"):
            // Max 1 edit distance (or 2 edits with high similarity >= 0.75)
            qLen <= 6 -> {
                dist <= 1 || (dist <= 2 && sim >= 0.75)
            }
            // Longer words (7+ chars, e.g. "banjare" vs "banjaare" / "banjaree"):
            // Max 2 edit distance, similarity >= 0.70
            else -> {
                dist <= 2 && sim >= 0.70
            }
        }
    }
}
