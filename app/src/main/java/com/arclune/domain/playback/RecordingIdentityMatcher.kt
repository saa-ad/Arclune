package com.arclune.domain.playback

import com.arclune.core.util.TimeUtils
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.search.RecordingVariantClassifier
import com.arclune.domain.search.RecordingVariantProfile
import com.arclune.domain.search.SearchQueryNormalizer
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

enum class MatchVerdict {
    ACCEPTED,
    REJECTED_VARIANT_MISMATCH,
    REJECTED_ARTIST_MISMATCH,
    REJECTED_TITLE_MISMATCH,
    REJECTED_DURATION_MISMATCH,
    REJECTED_LOW_CONFIDENCE
}

data class MatchEvaluation(
    val verdict: MatchVerdict,
    val confidence: Double,
    val isrcMatched: Boolean = false,
    val titleScore: Double = 0.0,
    val artistScore: Double = 0.0,
    val albumScore: Double = 0.0,
    val durationDeltaMs: Long? = null
) {
    val isAccepted: Boolean get() = verdict == MatchVerdict.ACCEPTED
}

/**
 * Multi-signal recording identity matcher verifying whether a playback-provider candidate
 * represents the same recording as the user-selected [RecordingIdentity].
 *
 * Explicitly prevents accidental substitution with remixes, covers, live recordings,
 * instrumental versions, karaoke, sped-up/slowed edits, tribute acts, parodies,
 * alternate edits, and music videos unless requested.
 */
@Singleton
class RecordingIdentityMatcher @Inject constructor() {

    fun evaluate(identity: RecordingIdentity, candidate: ProviderTrack): MatchEvaluation {
        val candidatePid = ProviderFormatter.canonicalProviderId(candidate.providerId)
            .ifBlank { candidate.providerId.trim().lowercase() }
        if (candidatePid == "itunes") {
            return MatchEvaluation(MatchVerdict.REJECTED_LOW_CONFIDENCE, confidence = 0.0)
        }

        val reqVariants = identity.requestedVariants
        val candVariants = RecordingVariantClassifier.classify(
            rawTitle = candidate.title,
            rawArtist = candidate.artist,
            rawAlbum = candidate.album
        )

        if (!arePlaybackVariantsCompatible(reqVariants, candVariants)) {
            return MatchEvaluation(MatchVerdict.REJECTED_VARIANT_MISMATCH, confidence = 0.0)
        }

        val normalizedReqIsrc = identity.isrc?.replace("-", "")?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
        val normalizedCandIsrc = (candidate.isrc ?: candidate.extra["isrc"])
            ?.replace("-", "")?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
        val isrcMatched = normalizedReqIsrc != null && normalizedReqIsrc == normalizedCandIsrc

        val canonicalReqId = identity.canonicalRecordingId?.trim()?.takeIf { it.isNotBlank() }
        val canonicalCandId = candidate.extra["canonical_recording_id"]?.trim()?.takeIf { it.isNotBlank() }
        val canonicalMatched = canonicalReqId != null && canonicalReqId == canonicalCandId

        val (reqBaseTitle, reqFeatured) = RecordingVariantClassifier.extractTitleAndFeaturedArtists(identity.title)
        val (candBaseTitle, candFeatured) = RecordingVariantClassifier.extractTitleAndFeaturedArtists(candidate.title)

        val titleScore = computeTitleSimilarity(reqBaseTitle, candBaseTitle)
        val reqArtists = buildList {
            addAll(RecordingVariantClassifier.splitArtistCredits(identity.mainArtist))
            addAll(identity.artistAliases.map { SearchQueryNormalizer.normalizeString(it) })
            addAll(reqFeatured.map { SearchQueryNormalizer.normalizeString(it) })
        }.filter { it.isNotBlank() }.distinct()

        val candArtists = buildList {
            addAll(RecordingVariantClassifier.splitArtistCredits(candidate.artist))
            addAll(candFeatured.map { SearchQueryNormalizer.normalizeString(it) })
        }.filter { it.isNotBlank() }.distinct()

        val artistScore = computeArtistSimilarity(reqArtists, candArtists)

        if (!canonicalMatched) {
            // Even when ISRCs appear to match, require minimal title/artist sanity to guard bad provider metadata.
            val minArtist = if (isrcMatched) 0.25 else MIN_ARTIST_SCORE
            val minTitle = if (isrcMatched) 0.35 else MIN_TITLE_SCORE
            if (artistScore < minArtist) {
                return MatchEvaluation(
                    verdict = MatchVerdict.REJECTED_ARTIST_MISMATCH,
                    confidence = 0.0,
                    titleScore = titleScore,
                    artistScore = artistScore
                )
            }
            if (titleScore < minTitle) {
                return MatchEvaluation(
                    verdict = MatchVerdict.REJECTED_TITLE_MISMATCH,
                    confidence = 0.0,
                    titleScore = titleScore,
                    artistScore = artistScore
                )
            }
        }

        val albumScore = computeAlbumSimilarity(identity.albumTitle, candidate.album)

        val reqDurMs = TimeUtils.normalizeDurationMs(identity.durationMs)
        val candDurMs = TimeUtils.normalizeDurationMs(candidate.durationMs)
        val durationDeltaMs = if (reqDurMs > 0L && candDurMs > 0L) abs(reqDurMs - candDurMs) else null

        var durationAdjustment = 0.0
        if (durationDeltaMs != null) {
            val longer = maxOf(reqDurMs, candDurMs).toDouble()
            val ratio = if (minOf(reqDurMs, candDurMs) > 0L) longer / minOf(reqDurMs, candDurMs).toDouble() else 2.0
            if (!isrcMatched && durationDeltaMs > HARD_DURATION_DELTA_MS && ratio >= HARD_DURATION_RATIO) {
                return MatchEvaluation(
                    verdict = MatchVerdict.REJECTED_DURATION_MISMATCH,
                    confidence = 0.0,
                    titleScore = titleScore,
                    artistScore = artistScore,
                    albumScore = albumScore,
                    durationDeltaMs = durationDeltaMs
                )
            }
            durationAdjustment = when {
                durationDeltaMs <= 3_000L -> 0.14
                durationDeltaMs <= 10_000L -> 0.08
                durationDeltaMs <= 20_000L -> 0.0
                durationDeltaMs <= 45_000L -> -0.10
                else -> -0.20
            }
        }

        val hasBothAlbums = !identity.albumTitle.isNullOrBlank() && !candidate.album.isNullOrBlank()
        var confidence = if (hasBothAlbums) {
            (titleScore * 0.45) + (artistScore * 0.35) + (albumScore * 0.10) + durationAdjustment
        } else {
            (titleScore * 0.50) + (artistScore * 0.40) + durationAdjustment
        }
        if (isrcMatched) confidence += 0.40
        if (canonicalMatched) confidence += 0.25
        if (identity.metadataProviderId == candidatePid && identity.metadataTrackId == candidate.providerTrackId) {
            confidence += 0.15
        }
        val clamped = confidence.coerceIn(0.0, 1.0)

        return if (clamped >= ACCEPTED_CONFIDENCE_THRESHOLD) {
            MatchEvaluation(
                verdict = MatchVerdict.ACCEPTED,
                confidence = clamped,
                isrcMatched = isrcMatched,
                titleScore = titleScore,
                artistScore = artistScore,
                albumScore = albumScore,
                durationDeltaMs = durationDeltaMs
            )
        } else {
            MatchEvaluation(
                verdict = MatchVerdict.REJECTED_LOW_CONFIDENCE,
                confidence = clamped,
                isrcMatched = isrcMatched,
                titleScore = titleScore,
                artistScore = artistScore,
                albumScore = albumScore,
                durationDeltaMs = durationDeltaMs
            )
        }
    }

    private fun arePlaybackVariantsCompatible(
        requested: RecordingVariantProfile,
        candidate: RecordingVariantProfile
    ): Boolean {
        return RecordingVariantClassifier.areVariantsCompatible(requested, candidate) &&
            requested.isExtendedOrEdit == candidate.isExtendedOrEdit &&
            requested.isMusicVideo == candidate.isMusicVideo
    }

    private fun computeTitleSimilarity(reqTitle: String, candTitle: String): Double {
        val normReq = SearchQueryNormalizer.normalizeString(reqTitle)
        val normCand = SearchQueryNormalizer.normalizeString(candTitle)
        if (normReq.isBlank() || normCand.isBlank()) return 0.0
        if (normReq == normCand) return 1.0

        val reqTokens = SearchQueryNormalizer.tokenize(normReq)
        val candTokens = SearchQueryNormalizer.tokenize(normCand)
        if (reqTokens.isEmpty() || candTokens.isEmpty()) return 0.0
        if (reqTokens == candTokens) return 0.98

        val reqSet = reqTokens.toSet()
        val candSet = candTokens.toSet()
        val intersection = reqSet.intersect(candSet).size
        val union = reqSet.union(candSet).size
        val jaccard = if (union > 0) intersection.toDouble() / union else 0.0
        val containment = intersection.toDouble() / reqSet.size

        return when {
            candSet.containsAll(reqSet) -> 0.72 + (0.20 * jaccard)
            reqSet.containsAll(candSet) && candSet.size >= (reqSet.size * 2 / 3) -> 0.65 + (0.20 * jaccard)
            else -> (jaccard * 0.65) + (containment * 0.35)
        }
    }

    private fun computeArtistSimilarity(reqArtists: List<String>, candArtists: List<String>): Double {
        if (reqArtists.isEmpty() || candArtists.isEmpty()) return 0.0

        val reqPrimary = reqArtists.first()
        val candPrimary = candArtists.first()
        if (reqPrimary == candPrimary) return 1.0

        val reqSet = reqArtists.toSet()
        val candSet = candArtists.toSet()
        if (candSet.contains(reqPrimary) || reqSet.contains(candPrimary)) return 0.90

        // Guard short-name false positives while allowing token matching on full artist names.
        val reqTokens = reqArtists.flatMap { SearchQueryNormalizer.tokenize(it) }.toSet()
        val candTokens = candArtists.flatMap { SearchQueryNormalizer.tokenize(it) }.toSet()
        if (reqTokens.isEmpty() || candTokens.isEmpty()) return 0.0
        val overlap = reqTokens.intersect(candTokens).size
        val ratio = overlap.toDouble() / maxOf(reqTokens.size, candTokens.size)
        val reqTokenSet = reqTokens
        val candTokenSet = candTokens
        return when {
            reqPrimary.length >= 4 && candPrimary.length >= 4 &&
                (candTokenSet.containsAll(SearchQueryNormalizer.tokenize(reqPrimary)) ||
                    reqTokenSet.containsAll(SearchQueryNormalizer.tokenize(candPrimary))) ->
                0.70.coerceAtLeast(ratio)
            else -> ratio
        }
    }

    private fun computeAlbumSimilarity(reqAlbum: String?, candAlbum: String?): Double {
        val normReq = SearchQueryNormalizer.normalizeString(reqAlbum)
        val normCand = SearchQueryNormalizer.normalizeString(candAlbum)
        if (normReq.isBlank() || normCand.isBlank()) return 0.0
        if (normReq == normCand) return 1.0
        val reqTokens = SearchQueryNormalizer.tokenize(normReq).toSet()
        val candTokens = SearchQueryNormalizer.tokenize(normCand).toSet()
        if (reqTokens.isEmpty() || candTokens.isEmpty()) return 0.0
        val union = reqTokens.union(candTokens).size
        return if (union > 0) reqTokens.intersect(candTokens).size.toDouble() / union else 0.0
    }

    private companion object {
        const val MIN_ARTIST_SCORE = 0.45
        const val MIN_TITLE_SCORE = 0.60
        const val ACCEPTED_CONFIDENCE_THRESHOLD = 0.68
        const val HARD_DURATION_DELTA_MS = 55_000L
        const val HARD_DURATION_RATIO = 1.55
    }
}
