package com.arclune.domain.search

import com.arclune.domain.model.DiscoveryItem
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test

class SearchRankerTest {

    private lateinit var queryNormalizer: SearchQueryNormalizer
    private lateinit var resultNormalizer: SearchResultNormalizer
    private lateinit var deduplicator: SearchDeduplicator
    private lateinit var scorer: SearchRelevanceScorer
    private lateinit var ranker: SearchRanker

    @Before
    fun setUp() {
        queryNormalizer = SearchQueryNormalizer()
        resultNormalizer = SearchResultNormalizer(queryNormalizer)
        deduplicator = SearchDeduplicator()
        scorer = SearchRelevanceScorer()
        ranker = SearchRanker(queryNormalizer, resultNormalizer, deduplicator, scorer)
    }

    // 1. Exact title beats partial title
    @Test
    fun exactTitle_beatsPartialTitle() {
        val exactTrack = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "1",
            title = "Taare",
            artist = "Banjaree"
        )
        val partialTrack = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "2",
            title = "Tera Taare",
            artist = "Other Artist"
        )

        val ranked = ranker.rank("Taare", listOf(partialTrack, exactTrack))

        assertThat(ranked.first().title).isEqualTo("Taare")
        assertThat(ranked[1].title).isEqualTo("Tera Taare")
    }

    // 2. Exact title + artist match ranks highly
    @Test
    fun exactTitlePlusArtistMatch_ranksHighly() {
        val target = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "1",
            title = "Taare",
            artist = "Banjaree"
        )
        val titleOnly = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "2",
            title = "Taare",
            artist = "Unrelated Artist"
        )
        val other = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "3",
            title = "Banjaree Anthem",
            artist = "Someone"
        )

        val ranked = ranker.rank("Taare Banjaree", listOf(other, titleOnly, target))

        assertThat(ranked.first()).isEqualTo(target)
    }

    // 3. Case normalization
    @Test
    fun caseNormalization_treatsDifferentCasesEquivalently() {
        val item = DiscoveryItem(
            provider = "jamendo",
            providerItemId = "1",
            title = "Taare",
            artist = "Banjaree"
        )

        val norm1 = resultNormalizer.normalize(item)
        val q1 = queryNormalizer.normalize("TAARE")
        val q2 = queryNormalizer.normalize("Taare")
        val q3 = queryNormalizer.normalize("taare")

        val score1 = scorer.score(norm1, q1)
        val score2 = scorer.score(norm1, q2)
        val score3 = scorer.score(norm1, q3)

        assertThat(score1).isEqualTo(score2)
        assertThat(score2).isEqualTo(score3)
    }

    // 4. Punctuation normalization
    @Test
    fun punctuationNormalization_comparesCleanly() {
        val itemPunct = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "1",
            title = "Taare!",
            artist = "Banjaree"
        )
        val norm = resultNormalizer.normalize(itemPunct)
        val query = queryNormalizer.normalize("Taare")

        val score = scorer.score(norm, query)
        assertThat(score).isAtLeast(1000.0)
    }

    // 5. Artist matching
    @Test
    fun artistMatching_queryMatchingArtist_ranksArtistStrongly() {
        val artistTrack = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "1",
            title = "Random Song Name",
            artist = "Banjaree"
        )
        val unrelated = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "2",
            title = "Unrelated",
            artist = "Other"
        )

        val ranked = ranker.rank("Banjaree", listOf(unrelated, artistTrack))
        assertThat(ranked.first().artist).isEqualTo("Banjaree")
    }

    // 6. Multi-token title + artist matching
    @Test
    fun multiTokenTitleArtistMatching_resolvesCorrectly() {
        val target = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "1",
            title = "Barsaat",
            artist = "Banjaree"
        )
        val partial = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "2",
            title = "Barsaat",
            artist = "Someone Else"
        )

        val ranked = ranker.rank("Barsaat Banjaree", listOf(partial, target))
        assertThat(ranked.first()).isEqualTo(target)
    }

    // 7. Genuine same-title/different-artist tracks remain separate
    @Test
    fun sameTitleDifferentArtist_remainSeparate() {
        val trackA = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "1",
            title = "Taare",
            artist = "Artist A"
        )
        val trackB = DiscoveryItem(
            provider = "jamendo",
            providerItemId = "2",
            title = "Taare",
            artist = "Artist B"
        )

        val ranked = ranker.rank("Taare", listOf(trackA, trackB))
        assertThat(ranked).hasSize(2)
        assertThat(ranked.map { it.artist }).containsExactly("Artist A", "Artist B")
    }

    // 8. Duplicate normalized title + artist collapse
    @Test
    fun duplicateNormalizedTitleAndArtist_collapseIntoSingleResult() {
        val trackA = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "1",
            title = "Taare",
            artist = "Banjaree",
            durationMs = 210000L
        )
        val trackB = DiscoveryItem(
            provider = "jamendo",
            providerItemId = "2",
            title = "TAARE!",
            artist = "banjaree",
            durationMs = 211000L // within 5s
        )

        val ranked = ranker.rank("Taare", listOf(trackA, trackB))
        assertThat(ranked).hasSize(1)

        val collapsed = ranked.first()
        // Alternate providers preserved
        assertThat(collapsed.extra["alternateProviders"]).contains("mp3pm")
        assertThat(collapsed.extra["alternateProviders"]).contains("jamendo")
    }

    // 9. Provider identity does not affect relevance
    @Test
    fun providerIdentity_doesNotAffectRelevanceScore() {
        val item1 = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "1",
            title = "Taare",
            artist = "Banjaree"
        )
        val item2 = DiscoveryItem(
            provider = "jamendo",
            providerItemId = "2",
            title = "Taare",
            artist = "Banjaree"
        )

        val norm1 = resultNormalizer.normalize(item1)
        val norm2 = resultNormalizer.normalize(item2)
        val query = queryNormalizer.normalize("Taare")

        val score1 = scorer.score(norm1, query)
        val score2 = scorer.score(norm2, query)

        assertThat(score1).isEqualTo(score2)
    }

    // 10. Empty or whitespace query behaves safely
    @Test
    fun emptyOrWhitespaceQuery_returnsOriginalItemsSafely() {
        val items = listOf(
            DiscoveryItem(provider = "mp3pm", providerItemId = "1", title = "A", artist = "B"),
            DiscoveryItem(provider = "jamendo", providerItemId = "2", title = "C", artist = "D")
        )

        assertThat(ranker.rank("", items)).isEqualTo(items)
        assertThat(ranker.rank("   ", items)).isEqualTo(items)
    }

    // 11. Fuzzy / partial matches never outrank a strong exact match
    @Test
    fun fuzzyOrPartialMatch_neverOutranksExactMatch() {
        val exact = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "1",
            title = "Taare",
            artist = "Banjaree"
        )
        val remix = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "2",
            title = "Taare (Remix)",
            artist = "DJ Mix"
        )
        val partial = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "3",
            title = "Main Taare Tod Ke",
            artist = "Singer"
        )

        val ranked = ranker.rank("Taare", listOf(partial, remix, exact))

        assertThat(ranked.first()).isEqualTo(exact)
    }

    // 12. "Tare" finds/ranks "Taare"
    @Test
    fun fuzzyMatching_tareRanksTaare() {
        val target = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "1",
            title = "Taare",
            artist = "Banjaree"
        )
        val unrelated = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "2",
            title = "Something Else",
            artist = "Other"
        )

        val ranked = ranker.rank("Tare", listOf(unrelated, target))
        assertThat(ranked.first()).isEqualTo(target)
    }

    // 13. "Taare" still ranks exact "Taare" above "Tare"
    @Test
    fun exactMatching_taareRanksExactAboveTare() {
        val exact = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "1",
            title = "Taare",
            artist = "Banjaree"
        )
        val fuzzy = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "2",
            title = "Tare",
            artist = "Banjaree"
        )
        val partial = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "3",
            title = "Tera Taare",
            artist = "Someone"
        )

        val ranked = ranker.rank("Taare", listOf(partial, fuzzy, exact))
        // Expected ordering: exact Taare > fuzzy Tare > partial Tera Taare
        assertThat(ranked[0]).isEqualTo(exact)
        assertThat(ranked[1]).isEqualTo(fuzzy)
        assertThat(ranked[2]).isEqualTo(partial)
    }

    // 14. "Banjare" can strongly match "Banjaare"
    @Test
    fun fuzzyMatching_banjareStronglyMatchesBanjaare() {
        val target = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "1",
            title = "Banjaare",
            artist = "Singer"
        )
        val unrelated = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "2",
            title = "Unrelated Track",
            artist = "Other"
        )

        val ranked = ranker.rank("Banjare", listOf(unrelated, target))
        assertThat(ranked.first()).isEqualTo(target)
    }

    // 15. "Banjare" can reasonably match "Banjaree"
    @Test
    fun fuzzyMatching_banjareMatchesBanjaree() {
        val target = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "1",
            title = "Song Name",
            artist = "Banjaree"
        )
        val unrelated = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "2",
            title = "Other Track",
            artist = "Other Artist"
        )

        val ranked = ranker.rank("Banjare", listOf(unrelated, target))
        assertThat(ranked.first()).isEqualTo(target)
    }

    // 16. Very short tokens do not produce broad fuzzy matches
    @Test
    fun fuzzyMatching_shortTokenGuardrail_doesNotProduceBroadMatches() {
        val item = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "1",
            title = "Taare",
            artist = "Banjaree"
        )
        val norm = resultNormalizer.normalize(item)
        val q = queryNormalizer.normalize("Ta")

        val score = scorer.score(norm, q)
        // "Ta" length is 2, so it cannot fuzzy match "Taare"
        assertThat(StringSimilarity.isFuzzyMatch("ta", "taare")).isFalse()
    }

    // 17. Completely unrelated words do not receive strong fuzzy scores
    @Test
    fun fuzzyMatching_unrelatedWords_doNotReceiveStrongFuzzyScores() {
        val item = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "1",
            title = "Taare",
            artist = "Banjaree"
        )
        val norm = resultNormalizer.normalize(item)
        val q = queryNormalizer.normalize("Elephant")

        val score = scorer.score(norm, q)
        assertThat(score).isEqualTo(0.0)
    }

    // 18. Exact artist beats weak fuzzy artist match
    @Test
    fun fuzzyMatching_exactArtistBeatsFuzzyArtist() {
        val exactArtist = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "1",
            title = "Some Song",
            artist = "Banjaree"
        )
        val fuzzyArtist = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "2",
            title = "Some Song",
            artist = "Banjare"
        )

        val ranked = ranker.rank("Banjaree", listOf(fuzzyArtist, exactArtist))
        assertThat(ranked.first()).isEqualTo(exactArtist)
    }

    // 19. Field awareness: fuzzy title beats fuzzy artist
    @Test
    fun fuzzyMatching_fieldAwareness_fuzzyTitleBeatsFuzzyArtist() {
        val titleMatch = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "1",
            title = "Banjaare",
            artist = "Unknown Artist"
        )
        val artistMatch = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "2",
            title = "Random Song",
            artist = "Banjaree"
        )

        val ranked = ranker.rank("Banjare", listOf(artistMatch, titleMatch))
        assertThat(ranked.first()).isEqualTo(titleMatch)
    }

    // 20. Multi-token misspelled query works
    @Test
    fun fuzzyMatching_multiTokenMisspelledQuery_resolvesCrossFieldCoverage() {
        val target = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "1",
            title = "Taare",
            artist = "Banjaree"
        )
        val unrelated = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "2",
            title = "Unrelated Song",
            artist = "Other Artist"
        )

        val ranked = ranker.rank("Tare Banjare", listOf(unrelated, target))
        assertThat(ranked.first()).isEqualTo(target)
    }

    // 21. Cross-provider metadata enrichment: JioSaavn playable audio inherits iTunes rich metadata
    @Test
    fun crossProviderDeduplication_jioSaavnAudioInheritsITunesMetadata() {
        val jioTrack = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "jio_track_123",
            title = "Hello (Official Audio)",
            artist = "Adele",
            album = null,
            artworkUrl = "https://c.saavncdn.com/thumb.jpg",
            durationMs = 295000L,
            extra = mapOf(
                "streamUri" to "https://aac.saavncdn.com/stream.mp4",
                "capabilities" to "SEARCH,METADATA,STREAM"
            )
        )
        val itunesTrack = DiscoveryItem(
            provider = "itunes",
            providerItemId = "itunes_track_456",
            title = "Hello",
            artist = "Adele",
            album = "25",
            artworkUrl = "https://itunes.com/highres_1000x1000.jpg",
            durationMs = 295000L,
            previewUrl = "https://itunes.com/preview.m4a"
        )

        val ranked = ranker.rank("Hello Adele", listOf(jioTrack, itunesTrack))
        assertThat(ranked).hasSize(1)

        val merged = ranked.first()
        // Audio playback identity comes strictly from JioSaavn
        assertThat(merged.provider).isEqualTo("jiosaavn")
        assertThat(merged.providerItemId).isEqualTo("jio_track_123")
        assertThat(merged.extra["streamUri"]).isEqualTo("https://aac.saavncdn.com/stream.mp4")
        assertThat(merged.extra["capabilities"]).isEqualTo("SEARCH,METADATA,STREAM")

        // Metadata comes strictly from iTunes
        assertThat(merged.title).isEqualTo("Hello")
        assertThat(merged.artist).isEqualTo("Adele")
        assertThat(merged.album).isEqualTo("25")
        assertThat(merged.artworkUrl).isEqualTo("https://itunes.com/highres_1000x1000.jpg")

        // Both providers retained in alternateProviders
        assertThat(merged.extra["alternateProviders"]).contains("jiosaavn")
        assertThat(merged.extra["alternateProviders"]).contains("itunes")
    }

    @Test
    fun exactPrefixPartialWeakRanking_ordersTracksByStrengthAndNeverLetsWeakPreferredProviderWin() {
        val weakPreferred = DiscoveryItem("jiosaavn", "js_weak", "Top Hits Anthem", "DJ Various")
        val partial = DiscoveryItem("audius", "au_partial", "Midnight Darshan Vibes", "Producer")
        val prefix = DiscoveryItem("itunes", "it_prefix", "Darshan Unplugged", "Singer")
        val exact = DiscoveryItem("internet_archive", "ia_exact", "Darshan", "Artist")

        val ranked = ranker.rank(
            rawQuery = "Darshan",
            items = listOf(weakPreferred, partial, prefix, exact),
            providerPrioritySelector = {
                when (it) {
                    "jiosaavn" -> 1
                    "audius" -> 2
                    "itunes" -> 3
                    else -> 4
                }
            }
        )

        assertThat(ranked.map { it.providerItemId })
            .containsExactly("ia_exact", "it_prefix", "au_partial", "js_weak")
            .inOrder()
    }

    @Test
    fun equivalentRelevance_breaksTiesDeterministicallyByProviderPriorityThenMetadataAndId() {
        val itemC = DiscoveryItem("itunes", "id_b", "Darshan", "Artist One", durationMs = 180_000L)
        val itemA = DiscoveryItem("jiosaavn", "id_c", "Darshan", "Artist Two", durationMs = 180_000L)
        val itemB = DiscoveryItem("jiosaavn", "id_a", "Darshan", "Artist Three", durationMs = 180_000L)

        val priority: (String) -> Int = { if (it == "jiosaavn") 1 else 3 }
        val run1 = ranker.rank("Darshan", listOf(itemC, itemA, itemB), providerPrioritySelector = priority)
        val run2 = ranker.rank("Darshan", listOf(itemB, itemC, itemA), providerPrioritySelector = priority)

        assertThat(run1.map { it.providerItemId }).containsExactly("id_a", "id_c", "id_b").inOrder()
        assertThat(run2.map { it.providerItemId }).containsExactly("id_a", "id_c", "id_b").inOrder()
    }

    @Test
    fun rankAlbumsAndArtists_rankExactAbovePrefixAbovePartialAboveWeak() {
        val albums = listOf(
            com.arclune.domain.catalog.CatalogAlbum("itunes", "a_weak", "Bollywood Gold", "Various"),
            com.arclune.domain.catalog.CatalogAlbum("itunes", "a_partial", "Songs of Darshan Era", "Compiler"),
            com.arclune.domain.catalog.CatalogAlbum("jamendo", "a_prefix", "Darshan Sessions", "Band"),
            com.arclune.domain.catalog.CatalogAlbum("audius", "a_exact", "Darshan", "Darshan")
        )
        val rankedAlbums = ranker.rankAlbums("Darshan", albums) { if (it == "itunes") 1 else 2 }
        assertThat(rankedAlbums.map { it.providerAlbumId })
            .containsExactly("a_exact", "a_prefix", "a_partial", "a_weak")
            .inOrder()

        val artists = listOf(
            com.arclune.domain.catalog.CatalogArtist("itunes", "ar_weak", "Unrelated Band"),
            com.arclune.domain.catalog.CatalogArtist("itunes", "ar_partial", "The Darshan Collective"),
            com.arclune.domain.catalog.CatalogArtist("jamendo", "ar_prefix", "Darshan Raval"),
            com.arclune.domain.catalog.CatalogArtist("audius", "ar_exact", "Darshan")
        )
        val rankedArtists = ranker.rankArtists("Darshan", artists) { if (it == "itunes") 1 else 2 }
        assertThat(rankedArtists.map { it.providerArtistId })
            .containsExactly("ar_exact", "ar_prefix", "ar_partial", "ar_weak")
            .inOrder()
    }
}
