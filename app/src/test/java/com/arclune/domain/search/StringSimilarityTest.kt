package com.arclune.domain.search

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StringSimilarityTest {

    @Test
    fun levenshteinDistance_computesExactDistances() {
        assertThat(StringSimilarity.levenshteinDistance("taare", "taare")).isEqualTo(0)
        assertThat(StringSimilarity.levenshteinDistance("tare", "taare")).isEqualTo(1)
        assertThat(StringSimilarity.levenshteinDistance("barsat", "barsaat")).isEqualTo(1)
        assertThat(StringSimilarity.levenshteinDistance("banjare", "banjaare")).isEqualTo(1)
        assertThat(StringSimilarity.levenshteinDistance("banjare", "banjaree")).isEqualTo(1)
        assertThat(StringSimilarity.levenshteinDistance("banjaare", "banjaree")).isEqualTo(2)
        assertThat(StringSimilarity.levenshteinDistance("", "abc")).isEqualTo(3)
        assertThat(StringSimilarity.levenshteinDistance("abc", "")).isEqualTo(3)
    }

    @Test
    fun similarity_normalizedRatios() {
        assertThat(StringSimilarity.similarity("taare", "taare")).isEqualTo(1.0)
        assertThat(StringSimilarity.similarity("tare", "taare")).isEqualTo(0.80)
        assertThat(StringSimilarity.similarity("banjare", "banjaare")).isEqualTo(0.875)
        assertThat(StringSimilarity.similarity("elephant", "taare")).isLessThan(0.3)
    }

    @Test
    fun isFuzzyMatch_shortTokenGuardrails_rejectsVeryShortTokens() {
        // Tokens under 3 characters must never fuzzy match
        assertThat(StringSimilarity.isFuzzyMatch("ta", "taare")).isFalse()
        assertThat(StringSimilarity.isFuzzyMatch("ba", "banjare")).isFalse()
        assertThat(StringSimilarity.isFuzzyMatch("t", "taare")).isFalse()
    }

    @Test
    fun isFuzzyMatch_shortTokens_requiresSameFirstCharacter() {
        // 4-letter words with different first character must be rejected
        assertThat(StringSimilarity.isFuzzyMatch("tare", "care")).isFalse()
        assertThat(StringSimilarity.isFuzzyMatch("tare", "bare")).isFalse()
        // Same initial character allows 1 edit
        assertThat(StringSimilarity.isFuzzyMatch("tare", "taare")).isTrue()
    }

    @Test
    fun isFuzzyMatch_validHinglishVariations_match() {
        assertThat(StringSimilarity.isFuzzyMatch("tare", "taare")).isTrue()
        assertThat(StringSimilarity.isFuzzyMatch("taare", "tare")).isTrue()
        assertThat(StringSimilarity.isFuzzyMatch("banjare", "banjaare")).isTrue()
        assertThat(StringSimilarity.isFuzzyMatch("banjare", "banjaree")).isTrue()
        assertThat(StringSimilarity.isFuzzyMatch("banjaare", "banjaree")).isTrue()
        assertThat(StringSimilarity.isFuzzyMatch("barsat", "barsaat")).isTrue()
    }

    @Test
    fun isFuzzyMatch_completelyUnrelatedWords_rejected() {
        assertThat(StringSimilarity.isFuzzyMatch("unrelated", "taare")).isFalse()
        assertThat(StringSimilarity.isFuzzyMatch("elephant", "banjaree")).isFalse()
        assertThat(StringSimilarity.isFuzzyMatch("metallica", "adele")).isFalse()
    }
}
