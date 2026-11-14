package com.arclune.data.lyrics

import com.arclune.domain.model.SyncedLine
import com.arclune.domain.search.StringSimilarity
import kotlin.math.abs
import kotlin.math.min

/**
 * Deterministic candidate validation. A provider returning lyrics is NOT a success;
 * only [LyricsCandidateValidation.isUsable] candidates may win and be cached.
 */
data class LyricsCandidateValidation(
    val isUsable: Boolean,
    val metadataScore: Float,
    val durationScore: Float,
    val completenessScore: Float,
    val timingScore: Float,
    val synchronizationScore: Float,
    val overallScore: Float,
    val warnings: List<String> = emptyList()
)

object LyricsCandidateValidator {

    const val MIN_TITLE_SIMILARITY = 0.45
    const val MIN_ARTIST_SIMILARITY = 0.40

    /**
     * Maximum metadata score for a candidate that carries no
     * provider-reported identity (blank title AND artist). Such a candidate
     * cannot prove it is the right song, so it may only win as a fallback
     * and must never outrank verified lyrics on metadata alone.
     */
    const val UNVERIFIED_IDENTITY_CAP = 0.75f

    // Duration tolerance: normal release variance allowed, 3:10 vs 5:40 rejected.
    private const val DURATION_FULL_MS = 5_000L
    private const val DURATION_GOOD_MS = 10_000L
    private const val DURATION_OK_MS = 15_000L
    private const val DURATION_POOR_MS = 30_000L

    fun validate(
        candidate: LyricsCandidate,
        metadata: LyricsTrackMetadata,
        actualDurationMs: Long = metadata.durationMs,
        parsedLines: List<SyncedLine>? = null
    ): LyricsCandidateValidation {
        val warnings = mutableListOf<String>()
        val candTitle = candidate.title.ifBlank { "" }
        val candArtist = candidate.artist.ifBlank { "" }

        val titleSim = similarity(metadata.normalizedTitle, candTitle.ifBlank { metadata.normalizedTitle }, metadata.title)
        val artistSim = similarity(metadata.normalizedArtist, candArtist.ifBlank { metadata.normalizedArtist }, metadata.artist)
        val albumSim = if (!metadata.normalizedAlbum.isNullOrBlank() && !candidate.album.isNullOrBlank()) {
            similarity(metadata.normalizedAlbum!!, candidate.album!!, "")
        } else 0.5

        // Version mismatch: candidate claims a different version than requested.
        var versionPenalty = 0f
        if (metadata.versionHints.isNotEmpty()) {
            val candLower = (candTitle + " " + candidate.rawLyrics.take(200)).lowercase()
            val missing = metadata.versionHints.filter { !candLower.contains(it) && !candidate.title.lowercase().contains(it) }
            if (missing.isNotEmpty()) {
                warnings.add("version-mismatch:missing=${missing.joinToString(",")}")
                versionPenalty = 0.15f
            }
        }

        var metadataScore = ((titleSim * 0.55 + artistSim * 0.35 + albumSim * 0.10) - versionPenalty)
            .toFloat().coerceIn(0f, 1f)

        // No independent identity claim (e.g. YTM/OVH payloads carry no track
        // metadata): the blank-title/artist similarity fallback would compare
        // the query against itself and score 1.0 vacuously. Cap it instead.
        if (candidate.title.isBlank() && candidate.artist.isBlank() &&
            metadataScore > UNVERIFIED_IDENTITY_CAP
        ) {
            warnings.add("unverified-identity:capped")
            metadataScore = UNVERIFIED_IDENTITY_CAP
        }

        // Hard rejection on wrong title/artist (when candidate actually claims metadata).
        if (candidate.title.isNotBlank() && titleSim < MIN_TITLE_SIMILARITY) {
            return reject("wrong-title sim=$titleSim", metadataScore, warnings)
        }
        if (candidate.artist.isNotBlank() && artistSim < MIN_ARTIST_SIMILARITY) {
            return reject("wrong-artist sim=$artistSim", metadataScore, warnings)
        }

        val durationScore = scoreDuration(actualDurationMs, candidate.durationMs, warnings)

        if (candidate.format == LyricsCandidateFormat.PLAIN || !candidate.format.isSynced) {
            return validatePlain(candidate, metadataScore, durationScore, warnings)
        }
        return validateSynced(candidate, metadata, actualDurationMs, metadataScore, durationScore, warnings, parsedLines)
    }

    private fun validatePlain(
        candidate: LyricsCandidate,
        metadataScore: Float,
        durationScore: Float,
        warnings: MutableList<String>
    ): LyricsCandidateValidation {
        val text = candidate.rawLyrics.trim()
        if (text.isBlank()) return reject("empty-plain", metadataScore, warnings)
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size < 2 && text.length < 30) {
            warnings.add("thin-plain")
        }
        // Duplicate/empty spam check.
        val distinct = lines.distinct().size
        if (lines.isNotEmpty() && distinct * 2 < lines.size) {
            warnings.add("duplicate-lines")
        }
        val completeness = (min(lines.size, 20) / 20f * 0.7f + min(text.length, 2000) / 2000f * 0.3f)
            .coerceIn(0.15f, 1f)
        val overall = (metadataScore * 0.55f + durationScore * 0.15f + completeness * 0.30f).coerceIn(0f, 1f)
        return LyricsCandidateValidation(
            isUsable = true,
            metadataScore = metadataScore,
            durationScore = durationScore,
            completenessScore = completeness,
            timingScore = 0.5f,
            synchronizationScore = 0f,
            overallScore = overall,
            warnings = warnings.toList()
        )
    }

    private fun validateSynced(
        candidate: LyricsCandidate,
        metadata: LyricsTrackMetadata,
        actualDurationMs: Long,
        metadataScore: Float,
        durationScore: Float,
        warnings: MutableList<String>,
        parsedLines: List<SyncedLine>?
    ): LyricsCandidateValidation {
        val lines = parsedLines ?: try {
            EnhancedLrcParser().parse(candidate.rawLyrics)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

        // Malformed: claims sync but nothing parses.
        if (lines.isEmpty()) {
            warnings.add("malformed-lrc")
            return reject("malformed-lrc", metadataScore, warnings, durationScore)
        }
        // Duplicate/empty lines.
        val texts = lines.map { it.text.trim() }.filter { it.isNotEmpty() }
        if (texts.size < lines.size) warnings.add("empty-lines")
        if (texts.isNotEmpty() && texts.distinct().size * 2 < texts.size) {
            warnings.add("duplicate-lines")
        }
        // Tiny payloads are suspicious for sync.
        if (lines.size < 3) warnings.add("few-lines:${lines.size}")

        // Monotonicity (strictly non-decreasing; equal timestamps suspicious).
        var nonMonotonic = 0
        var equalStamps = 0
        for (i in 1 until lines.size) {
            if (lines[i].timeMs < lines[i - 1].timeMs) nonMonotonic++
            else if (lines[i].timeMs == lines[i - 1].timeMs) equalStamps++
        }
        if (nonMonotonic > 0) {
            warnings.add("non-monotonic:$nonMonotonic")
            return reject("non-monotonic", metadataScore, warnings, durationScore)
        }
        if (equalStamps > lines.size / 3) warnings.add("many-equal-stamps")

        // Negative timestamps are clamped by parsers; detect suspicious clustering at 0.
        val atZero = lines.count { it.timeMs == 0L }
        if (atZero > 2) warnings.add("clustered-at-zero:$atZero")

        val firstTs = lines.first().timeMs
        val lastTs = lines.last().timeMs
        if (lastTs <= 0L || lastTs < 10_000L && lines.size > 5) {
            warnings.add("suspicious-range:last=$lastTs")
        }

        // Timeline coverage vs actual duration.
        var timingScore = 1f
        if (actualDurationMs > 0L) {
            // Beyond duration: strong penalty / rejection.
            val overrun = lastTs - actualDurationMs
            when {
                overrun > 60_000L -> {
                    warnings.add("beyond-duration:overrun=$overrun")
                    return reject("beyond-duration", metadataScore, warnings, durationScore)
                }
                overrun > 30_000L -> {
                    warnings.add("late-end:overrun=$overrun")
                    timingScore -= 0.45f
                }
                overrun > 15_000L -> {
                    warnings.add("late-end:overrun=$overrun")
                    timingScore -= 0.25f
                }
                overrun > 0L -> timingScore -= 0.08f
            }
            // Suspiciously late start: first line far into the track.
            if (firstTs > 90_000L) {
                warnings.add("late-start:first=$firstTs")
                timingScore -= 0.35f
            } else if (firstTs > 60_000L) {
                warnings.add("late-start:first=$firstTs")
                timingScore -= 0.20f
            }
            // Suspiciously short coverage: lyrics end before half the track.
            if (lastTs < actualDurationMs * 0.45f && lines.size > 3) {
                warnings.add("short-coverage:last=$lastTs dur=$actualDurationMs")
                timingScore -= 0.30f
            }
            // Bairagi/out-of-sync guard: parsed span wildly exceeds/underruns
            // duration while duration metadata disagrees -> durationScore already low;
            // combine into timing.
            if (durationScore < 0.25f) {
                warnings.add("duration-mismatch-guard")
                timingScore -= 0.25f
            }
        } else {
            // No ground-truth duration: sanity only (absurd spans).
            if (lastTs > 15 * 60_000L) {
                warnings.add("absurd-span:last=$lastTs")
                timingScore -= 0.3f
            }
        }

        // Word sync bonus only when word timings are themselves sane.
        val wordLines = lines.count { it.words.isNotEmpty() }
        var syncScore = if (wordLines == 0) 0.55f else 0.8f
        if (wordLines > 0) {
            // Spot-check word monotonicity within first lines.
            var badWords = 0
            for (l in lines.take(10)) {
                for (i in 1 until l.words.size) {
                    if (l.words[i].startOffsetMs < l.words[i - 1].startOffsetMs) badWords++
                }
            }
            if (badWords > 0) {
                warnings.add("bad-word-order:$badWords")
                syncScore = 0.3f
            } else if (wordLines.toFloat() / lines.size.toFloat() > 0.5f) {
                syncScore = 0.95f
            }
        }

        // Gaps: enormous single gaps suggest wrong song structure.
        var maxGap = 0L
        for (i in 1 until lines.size) maxGap = maxOf(maxGap, lines[i].timeMs - lines[i - 1].timeMs)
        if (actualDurationMs > 0L && maxGap > actualDurationMs * 0.5f && lines.size > 4) {
            warnings.add("giant-gap:$maxGap")
            timingScore -= 0.2f
        }

        timingScore = timingScore.coerceIn(0f, 1f)
        val completeness = (min(lines.size, 40) / 40f * 0.6f +
            min(texts.joinToString(" ").length, 3000) / 3000f * 0.4f).coerceIn(0.1f, 1f)

        // A badly synchronized LRC must not outrank correct plain lyrics:
        // require minimum timing for usability.
        if (timingScore < 0.35f) {
            warnings.add("bad-timing:score=$timingScore")
            return LyricsCandidateValidation(
                isUsable = false,
                metadataScore = metadataScore,
                durationScore = durationScore,
                completenessScore = completeness,
                timingScore = timingScore,
                synchronizationScore = syncScore,
                overallScore = (metadataScore * 0.4f + durationScore * 0.2f + timingScore * 0.3f + completeness * 0.1f),
                warnings = warnings.toList()
            )
        }

        val overall = (metadataScore * 0.38f + durationScore * 0.22f +
            timingScore * 0.20f + completeness * 0.10f + syncScore * 0.10f).coerceIn(0f, 1f)
        return LyricsCandidateValidation(
            isUsable = true,
            metadataScore = metadataScore,
            durationScore = durationScore,
            completenessScore = completeness,
            timingScore = timingScore,
            synchronizationScore = syncScore,
            overallScore = overall,
            warnings = warnings.toList()
        )
    }

    private fun scoreDuration(actualMs: Long, candidateMs: Long, warnings: MutableList<String>): Float {
        if (actualMs <= 0L || candidateMs <= 0L) return 0.5f // unknown: neutral, never decisive
        val diff = abs(actualMs - candidateMs)
        return when {
            diff <= DURATION_FULL_MS -> 1f
            diff <= DURATION_GOOD_MS -> 0.8f
            diff <= DURATION_OK_MS -> {
                warnings.add("duration-drift:$diff")
                0.55f
            }
            diff <= DURATION_POOR_MS -> {
                warnings.add("duration-mismatch:$diff")
                0.25f
            }
            else -> {
                warnings.add("duration-reject:$diff")
                0f
            }
        }
    }

    private fun similarity(normalizedWant: String, candidateRaw: String, fallbackRaw: String): Double {
        val want = normalizedWant.trim().lowercase()
        var got = LyricsTrackMetadata.normalizeText(candidateRaw).trim().lowercase()
        if (got.isEmpty()) got = LyricsTrackMetadata.normalizeText(fallbackRaw).trim().lowercase()
        if (want.isEmpty() && got.isEmpty()) return 1.0
        if (want.isEmpty() || got.isEmpty()) return 0.0
        if (want == got) return 1.0
        // Token containment boost for "title (extra)" vs "title".
        if (got.contains(want) || want.contains(got)) {
            val base = StringSimilarity.similarity(want, got)
            return maxOf(base, 0.75)
        }
        return StringSimilarity.similarity(want, got)
    }

    private fun reject(
        reason: String,
        metadataScore: Float,
        warnings: MutableList<String>,
        durationScore: Float = 0.5f
    ): LyricsCandidateValidation {
        warnings.add("reject:$reason")
        return LyricsCandidateValidation(
            isUsable = false,
            metadataScore = metadataScore,
            durationScore = durationScore,
            completenessScore = 0f,
            timingScore = 0f,
            synchronizationScore = 0f,
            overallScore = 0f,
            warnings = warnings.toList()
        )
    }
}
