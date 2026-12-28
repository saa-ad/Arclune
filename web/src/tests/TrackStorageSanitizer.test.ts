import { describe, it, expect } from 'vitest';
import {
  sanitizeTrackForStorage,
  sanitizeTracksForStorage
} from '../services/storage/TrackStorageSanitizer';
import { Track } from '../types';

describe('TrackStorageSanitizer', () => {
  const fullTrack: Track = {
    id: 'jiosaavn:9-spl1EK',
    title: 'Maikhana',
    artist: 'Aric',
    album: 'Maikhana',
    durationMs: 147000,
    artworkUrl: 'https://c.saavncdn.com/916/Maikhana-500x500.jpg',
    provider: 'jiosaavn',
    providerTrackId: '9-spl1EK',
    playbackType: 'full',
    streamUri: 'https://aac.saavncdn.com/916/maikhana_320.mp4',
    previewUrl: 'https://audio-ssl.itunes.apple.com/preview.m4a',
    capabilities: ['SEARCH', 'METADATA', 'STREAM', 'LYRICS'],
    genre: 'Pop'
  };

  it('omits streamUri entirely from the returned object', () => {
    const sanitized = sanitizeTrackForStorage(fullTrack);

    expect((sanitized as any).streamUri).toBeUndefined();
    expect('streamUri' in sanitized).toBe(false);
  });

  it('preserves previewUrl and all other metadata intact', () => {
    const sanitized = sanitizeTrackForStorage(fullTrack);

    expect(sanitized.id).toBe(fullTrack.id);
    expect(sanitized.title).toBe(fullTrack.title);
    expect(sanitized.artist).toBe(fullTrack.artist);
    expect(sanitized.album).toBe(fullTrack.album);
    expect(sanitized.durationMs).toBe(fullTrack.durationMs);
    expect(sanitized.artworkUrl).toBe(fullTrack.artworkUrl);
    expect(sanitized.provider).toBe(fullTrack.provider);
    expect(sanitized.providerTrackId).toBe(fullTrack.providerTrackId);
    expect(sanitized.playbackType).toBe(fullTrack.playbackType);
    expect(sanitized.previewUrl).toBe('https://audio-ssl.itunes.apple.com/preview.m4a');
    expect(sanitized.capabilities).toEqual(fullTrack.capabilities);
    expect(sanitized.genre).toBe('Pop');
  });

  it('does not mutate the original input track object', () => {
    const inputCopy = { ...fullTrack };
    const sanitized = sanitizeTrackForStorage(fullTrack);

    expect(sanitized).not.toBe(fullTrack);
    expect(fullTrack.streamUri).toBe('https://aac.saavncdn.com/916/maikhana_320.mp4');
    expect(fullTrack).toEqual(inputCopy);
  });

  it('sanitizes arrays of tracks consistently', () => {
    const track2: Track = {
      ...fullTrack,
      id: 'audius:aud-123',
      streamUri: 'https://audius.co/stream/123'
    };

    const arrayInput = [fullTrack, track2];
    const sanitizedArray = sanitizeTracksForStorage(arrayInput);

    expect(sanitizedArray.length).toBe(2);
    expect('streamUri' in sanitizedArray[0]).toBe(false);
    expect('streamUri' in sanitizedArray[1]).toBe(false);
    expect(sanitizedArray[0].id).toBe(fullTrack.id);
    expect(sanitizedArray[1].id).toBe('audius:aud-123');

    // Original array and tracks unmutated
    expect(fullTrack.streamUri).toBeDefined();
    expect(track2.streamUri).toBeDefined();
  });

  it('handles empty, null, or undefined gracefully', () => {
    expect(sanitizeTrackForStorage(null as any)).toBeNull();
    expect(sanitizeTrackForStorage(undefined as any)).toBeUndefined();
    expect(sanitizeTracksForStorage([] as any)).toEqual([]);
    expect(sanitizeTracksForStorage(null as any)).toEqual([]);
  });
});
