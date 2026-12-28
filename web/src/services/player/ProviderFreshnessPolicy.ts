import { Track } from '../../types';

export type ProviderFreshnessCategory =
  | 'refresh_required'
  | 'stable_direct'
  | 'preview_only'
  | 'unsupported';

export interface ProviderFreshnessEvaluation {
  category: ProviderFreshnessCategory;
  reason: string;
}

/**
 * Evaluates the freshness category of a track's stream URL based on provider guarantees.
 *
 * Distinguishes:
 * - refresh_required: Catalog/search stream URLs are ephemeral and unsafe to reuse without dynamic resolution.
 * - stable_direct: Eligible for direct reuse under current application policy without prior fresh resolution,
 *   not a guarantee of permanent validity (if direct playback fails, playback recovery handles resolution).
 * - preview_only: A preview URL is intentionally playable and must not be mistaken for a full stream (e.g. iTunes).
 * - unsupported: No valid playback URL is available.
 */
export function evaluateProviderFreshness(track: Track): ProviderFreshnessEvaluation {
  if (!track) {
    return { category: 'unsupported', reason: 'Track is null or undefined' };
  }

  const provider = (track.provider || '').toLowerCase();
  const id = (track.id || '').toLowerCase();
  const playbackType = track.playbackType;

  // 1. Preview-only detection
  if (playbackType === 'preview' || provider === 'itunes' || id.startsWith('itunes:')) {
    if (track.previewUrl || track.streamUri) {
      return { category: 'preview_only', reason: 'Track is designated preview-only (iTunes 30s preview)' };
    }
    return { category: 'unsupported', reason: 'Preview track has no previewUrl or streamUri' };
  }

  // 2. Refresh-required dynamic streaming providers with signed/ephemeral CDN tokens:
  // - JioSaavn: Ephemeral Saavncdn CDN tokens with edge expiration.
  // - KuGou: Ephemeral session-scoped player CDN URLs.
  // - NetEase: Ephemeral encrypted EAPI player CDN tokens.
  // These providers generate signed tokens that expire across sessions; incoming catalog/persisted
  // streamUri values cannot be trusted and must always be refreshed when playback starts.
  const isSaavn = provider === 'jiosaavn' || id.startsWith('jiosaavn:') || id.startsWith('jio:');
  const isKuGou = provider === 'kugou' || id.startsWith('kugou:');
  const isNetEase = provider === 'netease' || id.startsWith('netease:');

  const hasEphemeralCdnToken = typeof track.streamUri === 'string' && (
    track.streamUri.includes('saavncdn.com') ||
    track.streamUri.includes('kugou.com') ||
    track.streamUri.includes('126.net') ||
    track.streamUri.includes('163.com')
  );

  if (isSaavn || isKuGou || isNetEase || hasEphemeralCdnToken) {
    return {
      category: 'refresh_required',
      reason: `Provider "${provider || 'dynamic'}" uses signed/ephemeral CDN tokens requiring fresh dynamic resolution.`
    };
  }

  // 3. Direct Storage Cluster / Redirect / Direct Providers:
  // - Jamendo: Official mp32 stream links are direct storage cluster URLs (storage.jamendo.com/download/track/...).
  //   They do not use short-lived signed edge tokens. If streamUri is already present, it is eligible for direct
  //   reuse under current application policy (not guaranteed permanently valid; error recovery handles failures).
  //   If streamUri is missing (e.g. after storage sanitization), dynamic resolution is required.
  // - Audius: Stream URLs generated from discovery nodes are redirecting endpoints (/tracks/:id/stream) followed
  //   by the browser. If streamUri is present, it is eligible for direct reuse (not guaranteed permanently valid;
  //   if a decentralized content node rotates or fails, playback recovery triggers fresh resolution).
  //   If streamUri is missing, dynamic resolution is required.
  // - Archive.org: Public download links (archive.org/download/...). Eligible for direct reuse when streamUri exists.
  //   If streamUri is missing, metadata resolution is required.
  const isJamendo = provider === 'jamendo' || id.startsWith('jamendo:');
  const isAudius = provider === 'audius' || id.startsWith('audius:');
  const isArchive =
    provider === 'internet_archive' ||
    provider === 'archiveorg' ||
    provider === 'musopen' ||
    id.startsWith('archiveorg:') ||
    id.startsWith('internet_archive:') ||
    id.startsWith('musopen:');

  if (isJamendo || isAudius || isArchive) {
    if (track.streamUri && typeof track.streamUri === 'string' && (track.streamUri.startsWith('http') || track.streamUri.includes('archive.org/download/'))) {
      return {
        category: 'stable_direct',
        reason: `Provider "${provider}" provides stream URL eligible for direct reuse under current policy.`
      };
    }
    // If streamUri is missing or empty, resolution is required
    return {
      category: 'refresh_required',
      reason: `Provider "${provider}" track requires stream URL resolution (streamUri missing).`
    };
  }

  if (provider === 'local' || provider === 'device' || id.startsWith('local:') || id.startsWith('device:')) {
    if (track.streamUri) {
      return { category: 'stable_direct', reason: 'Local/device audio stream eligible for direct reuse' };
    }
  }

  if (track.streamUri && (track.streamUri.startsWith('blob:') || track.streamUri.startsWith('data:'))) {
    return { category: 'stable_direct', reason: 'Blob or data URI eligible for direct reuse' };
  }

  if (track.streamUri) {
    return { category: 'stable_direct', reason: 'Direct stream URI on unclassified provider eligible for direct reuse' };
  }

  if (track.previewUrl) {
    return { category: 'preview_only', reason: 'Only previewUrl is available' };
  }

  return { category: 'unsupported', reason: 'No playable streamUri or previewUrl available' };
}

/**
 * Validates that a resolver result authentically matches the requested track's identity.
 *
 * Rules:
 * - Identified providers: provider MUST match and track ID / providerTrackId MUST match.
 * - Matching ID from a different provider is rejected.
 * - Matching providerTrackId from a different provider is rejected.
 * - Missing identity (missing both id and providerTrackId) is rejected for identified providers.
 * - Unmapped/local fallback: if both have explicit IDs that conflict, result is rejected.
 */
export function isResolverIdentityValid(
  requestedTrack: Track,
  resolvedTrack: Track | null | undefined
): boolean {
  if (!requestedTrack || !resolvedTrack) return false;

  // Must provide at least one playable audio link
  if (!resolvedTrack.streamUri && !resolvedTrack.previewUrl) return false;

  const reqProvider = (requestedTrack.provider || '').toLowerCase();
  const resProvider = (resolvedTrack.provider || '').toLowerCase();

  // Identified provider check
  if (reqProvider && reqProvider !== 'local' && reqProvider !== 'unknown') {
    // 1. Exact provider identity equality required; a missing resolved provider must be rejected
    if (!resProvider || resProvider !== reqProvider) {
      return false;
    }

    // 2. Track ID or providerTrackId must match
    const reqTrackId = requestedTrack.id;
    const resTrackId = resolvedTrack.id;
    const reqProviderTrackId = requestedTrack.providerTrackId || reqTrackId.replace(/^[^:]+:/, '');
    const resProviderTrackId = resolvedTrack.providerTrackId || (resTrackId ? resTrackId.replace(/^[^:]+:/, '') : '');

    // Neither resTrackId nor resProviderTrackId can be completely empty
    if (!resTrackId && !resProviderTrackId) {
      return false;
    }

    // ProviderTrackId match check
    if (resProviderTrackId && reqProviderTrackId && resProviderTrackId !== reqProviderTrackId) {
      return false;
    }

    // Full ID match check if providerTrackId is not present
    if (resTrackId && reqTrackId && resTrackId !== reqTrackId) {
      if (!resProviderTrackId || resProviderTrackId !== reqProviderTrackId) {
        return false;
      }
    }

    return true;
  }

  // Unmapped or local fallback
  if (requestedTrack.id && resolvedTrack.id && requestedTrack.id !== resolvedTrack.id) {
    return false;
  }

  return true;
}

/**
 * Safely merges a validated resolver result into the original requested track,
 * strictly preserving the original selected track's identity and user-facing metadata.
 */
export function mergeResolvedTrackStream(
  requestedTrack: Track,
  resolvedTrack: Track
): Track {
  return {
    ...requestedTrack,
    streamUri: resolvedTrack.streamUri,
    previewUrl: resolvedTrack.previewUrl || requestedTrack.previewUrl,
    playbackType: resolvedTrack.streamUri
      ? 'full'
      : (resolvedTrack.previewUrl ? 'preview' : requestedTrack.playbackType),
    // Strictly preserve original requested track identity and metadata
    id: requestedTrack.id,
    provider: requestedTrack.provider,
    providerTrackId: requestedTrack.providerTrackId,
    title: requestedTrack.title,
    artist: requestedTrack.artist,
    album: requestedTrack.album,
    durationMs: resolvedTrack.durationMs || requestedTrack.durationMs,
    artworkUrl: resolvedTrack.artworkUrl || requestedTrack.artworkUrl,
    capabilities: requestedTrack.capabilities
  };
}
