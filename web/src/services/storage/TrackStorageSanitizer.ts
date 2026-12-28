import { Track } from '../../types';

/**
 * Sanitizes a Track object for persistent storage or session serialization.
 *
 * Requirements:
 * - Return a new object without mutating the input track.
 * - Omit `streamUri` entirely (omits key from persistent representation).
 * - Preserve `previewUrl` (e.g. for preview playback).
 * - Preserve all other metadata (id, provider, providerTrackId, title, artist, album, durationMs, artworkUrl, etc.).
 */
export function sanitizeTrackForStorage<T extends Partial<Track>>(track: T): Omit<T, 'streamUri'> {
  if (!track || typeof track !== 'object') {
    return track;
  }
  const { streamUri: _omitted, ...cleanTrack } = track;
  return cleanTrack;
}

/**
 * Sanitizes an array of Track objects for persistent storage or session serialization.
 */
export function sanitizeTracksForStorage<T extends Partial<Track>>(tracks: T[]): Omit<T, 'streamUri'>[] {
  if (!Array.isArray(tracks)) {
    return [];
  }
  return tracks.map(track => sanitizeTrackForStorage(track));
}
