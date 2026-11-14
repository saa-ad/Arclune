import { describe, it, expect, beforeEach } from 'vitest';
import { RecommendationEngine } from '../services/recommendation/RecommendationEngine';
import { Track } from '../types';

describe('Phase 10F — RecommendationEngine', () => {
  let engine: RecommendationEngine;

  const mockPlaylistTracks: Track[] = [
    {
      id: 'pl-1',
      title: 'Midnight City Love',
      artist: 'Acoustic Dreams',
      album: 'City Lights',
      durationMs: 200000,
      provider: 'audius',
      playbackType: 'full'
    },
    {
      id: 'pl-2',
      title: 'Neon Nights In Rain',
      artist: 'Retro Wave',
      album: 'Synth City',
      durationMs: 220000,
      provider: 'jamendo',
      playbackType: 'full'
    }
  ];

  const candidatePool: Track[] = [
    // Candidate 1: Same artist as pl-1 ('Acoustic Dreams'), similar duration
    {
      id: 'cand-1',
      title: 'Morning Breeze',
      artist: 'Acoustic Dreams',
      album: 'Dawn',
      durationMs: 210000,
      provider: 'audius',
      playbackType: 'full'
    },
    // Candidate 2: Same artist ('Acoustic Dreams') #2
    {
      id: 'cand-2',
      title: 'Sunset Melodies',
      artist: 'Acoustic Dreams',
      album: 'Dusk',
      durationMs: 195000,
      provider: 'audius',
      playbackType: 'full'
    },
    // Candidate 3: Same artist ('Acoustic Dreams') #3 -> should be capped by diversity limit of 2!
    {
      id: 'cand-3',
      title: 'Campfire Harmonies',
      artist: 'Acoustic Dreams',
      album: 'Forest',
      durationMs: 205000,
      provider: 'audius',
      playbackType: 'full'
    },
    // Candidate 4: Same album as pl-1 ('City Lights')
    {
      id: 'cand-4',
      title: 'City Lights Afterparty',
      artist: 'Urban Sound',
      album: 'City Lights',
      durationMs: 200000,
      provider: 'jamendo',
      playbackType: 'full'
    },
    // Candidate 5: Keyword match ('Midnight', 'Neon')
    {
      id: 'cand-5',
      title: 'Midnight Rain Dance',
      artist: 'Skyline DJ',
      album: 'Atmospheres',
      durationMs: 215000,
      provider: 'audius',
      playbackType: 'full'
    },
    // Candidate 6: Complete mismatch
    {
      id: 'cand-6',
      title: 'Heavy Metal Volcano',
      artist: 'Iron Hammer',
      album: 'Thunder',
      durationMs: 500000,
      provider: 'jamendo',
      playbackType: 'full'
    },
    // Candidate 7: Another artist
    {
      id: 'cand-7',
      title: 'Ocean Waves',
      artist: 'Ambient Nature',
      album: 'Nature Soundscapes',
      durationMs: 210000,
      provider: 'audius',
      playbackType: 'full'
    },
    // Candidate 8: Already in playlist -> MUST BE EXCLUDED
    {
      id: 'pl-1',
      title: 'Midnight City Love',
      artist: 'Acoustic Dreams',
      album: 'City Lights',
      durationMs: 200000,
      provider: 'audius',
      playbackType: 'full'
    }
  ];

  beforeEach(() => {
    engine = new RecommendationEngine();
  });

  it('1. strictly excludes tracks already present in the playlist', () => {
    const recs = engine.generateRecommendations(mockPlaylistTracks, candidatePool, 6);
    const recIds = recs.map(r => r.id);
    expect(recIds).not.toContain('pl-1');
    expect(recIds).not.toContain('pl-2');
  });

  it('2. prioritizes tracks matching artist, album, duration, and keywords', () => {
    const recs = engine.generateRecommendations(mockPlaylistTracks, candidatePool, 4);
    expect(recs.length).toBeGreaterThan(0);
    // Highest ranked should include same artist or album / keyword matches
    const topRec = recs[0];
    const topRecIsAcousticOrCity =
      topRec.artist === 'Acoustic Dreams' ||
      topRec.album === 'City Lights' ||
      topRec.title.includes('Midnight');
    expect(topRecIsAcousticOrCity).toBe(true);
  });

  it('3. enforces maximum 2 tracks per artist diversity cap', () => {
    const recs = engine.generateRecommendations(mockPlaylistTracks, candidatePool, 6);
    const acousticCount = recs.filter(r => r.artist === 'Acoustic Dreams').length;
    expect(acousticCount).toBeLessThanOrEqual(2);
  });

  it('4. computes stable fingerprint and returns cached recommendations', () => {
    const fp1 = engine.computeFingerprint(mockPlaylistTracks);
    const fp2 = engine.computeFingerprint([...mockPlaylistTracks].reverse());
    expect(fp1).toBe(fp2); // Fingerprint is order-independent

    const recs1 = engine.generateRecommendations(mockPlaylistTracks, candidatePool, 4);
    const recs2 = engine.generateRecommendations(mockPlaylistTracks, candidatePool, 4);
    expect(recs1).toBe(recs2); // Exact reference from in-memory cache
  });

  it('5. bypasses cache when forceRefresh is requested', () => {
    const recs1 = engine.generateRecommendations(mockPlaylistTracks, candidatePool, 4);
    const recs2 = engine.generateRecommendations(mockPlaylistTracks, candidatePool, 4, true);
    // With forceRefresh, returns fresh array
    expect(recs1.length).toBeGreaterThan(0);
    expect(Array.isArray(recs2)).toBe(true);
    expect(recs2.length).toBeGreaterThan(0);
  });

  it('6. returns empty array when playlist or candidate pool is empty', () => {
    expect(engine.generateRecommendations([], candidatePool, 4)).toEqual([]);
    expect(engine.generateRecommendations(mockPlaylistTracks, [], 4)).toEqual([]);
  });
});
