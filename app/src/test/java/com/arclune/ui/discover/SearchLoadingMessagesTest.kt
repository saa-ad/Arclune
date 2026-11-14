package com.arclune.ui.discover

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The loading micro-copy catalogue: short, casual, non-technical, and
 * free of fabricated progress. Selection happens once per search in
 * [DiscoverViewModel]; these tests pin the catalogue contract.
 */
class SearchLoadingMessagesTest {

    @Test
    fun catalogue_isNonEmptyAndConcise() {
        assertThat(SearchLoadingMessages.MESSAGES).isNotEmpty()
        // Small set: varied without being noisy. Short enough for one line.
        assertThat(SearchLoadingMessages.MESSAGES.size).isAtMost(8)
        SearchLoadingMessages.MESSAGES.forEach {
            assertThat(it).isNotEmpty()
            assertThat(it.length).isAtMost(48)
        }
    }

    @Test
    fun catalogue_containsNoFakeProgress() {
        SearchLoadingMessages.MESSAGES.forEach {
            assertThat(it).doesNotContain("%")
            assertThat(it.lowercase()).doesNotContain("complete")
        }
    }

    @Test
    fun pick_returnsCatalogueMember() {
        repeat(25) {
            assertThat(SearchLoadingMessages.MESSAGES)
                .contains(SearchLoadingMessages.pick())
        }
    }

    @Test
    fun pick_isSeededDeterministic() {
        val seed = kotlin.random.Random(42)
        val first = SearchLoadingMessages.pick(seed)
        val again = SearchLoadingMessages.pick(kotlin.random.Random(42))
        assertThat(first).isEqualTo(again)
    }

    @Test
    fun pick_variesAcrossSearches() {
        val seen = (1..50).map { SearchLoadingMessages.pick() }.toSet()
        // Randomized per search start — not the same phrase every time.
        assertThat(seen.size).isGreaterThan(1)
    }
}
