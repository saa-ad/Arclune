import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { PlaybackController } from '../services/player/PlaybackController';
import { LrcParser } from '../services/lyrics/LrcParser';
import { settingsRepository } from '../services/storage/SettingsRepository';
import { Track, SyncedLyricLine } from '../types';

class MockAudioElement {
  public src = '';
  public crossOrigin: string | null = null;
  public currentTime = 0;
  public duration = 180;
  public volume = 1;
  public muted = false;
  public paused = true;
  public ended = false;
  public readyState = 4;
  public error: any = null;

  private listeners: Record<string, Function[]> = {};

  addEventListener(event: string, cb: Function) {
    if (!this.listeners[event]) this.listeners[event] = [];
    this.listeners[event].push(cb);
  }

  removeEventListener(event: string, cb: Function) {
    if (this.listeners[event]) {
      this.listeners[event] = this.listeners[event].filter(l => l !== cb);
    }
  }

  dispatchEvent(event: string) {
    this.listeners[event]?.forEach(cb => cb());
  }

  load() {
    this.dispatchEvent('loadedmetadata');
    this.dispatchEvent('canplay');
  }

  async play() {
    this.paused = false;
    this.dispatchEvent('play');
    this.dispatchEvent('playing');
  }

  pause() {
    this.paused = true;
    this.dispatchEvent('pause');
  }
}

describe('Phase 8.5 Playtest Corrections & Full Player Experience', () => {
  const dummyTrack1: Track = {
    id: 'track-1',
    title: 'Starfall Reverie',
    artist: 'Celestial Echoes',
    album: 'Cosmic Horizons',
    durationMs: 180000,
    streamUri: 'https://cdn.example.com/audio1.mp3',
    artworkUrl: 'https://cdn.example.com/cover1.jpg',
    provider: 'audius',
    playbackType: 'full',
    isLiked: false
  };

  const dummyTrack2: Track = {
    id: 'track-2',
    title: 'Neon Drift',
    artist: 'Synthwave Pilot',
    album: 'Retrograde',
    durationMs: 210000,
    streamUri: 'https://cdn.example.com/audio2.mp3',
    artworkUrl: 'https://cdn.example.com/cover2.jpg',
    provider: 'jiosaavn',
    playbackType: 'full',
    isLiked: true
  };

  let mockAudio: MockAudioElement;

  beforeEach(() => {
    vi.clearAllMocks();
    mockAudio = new MockAudioElement();
    const MockAudioConstructor = vi.fn(function () {
      return mockAudio;
    });
    vi.stubGlobal('Audio', MockAudioConstructor);

    const mockDoc = {
      visibilityState: 'visible',
      addEventListener: vi.fn(),
      removeEventListener: vi.fn()
    };
    vi.stubGlobal('document', mockDoc);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe('P0 — Shared Playback State & Progress Subscriptions', () => {
    it('notifies progress subscribers on timeupdate with accurate position and ratio', () => {
      const controller = new PlaybackController([dummyTrack1, dummyTrack2], 0);
      const progressUpdates: any[] = [];

      const unsubscribe = controller.subscribeProgress((progress) => {
        progressUpdates.push(progress);
      });

      // Initial progress update delivered on subscription
      expect(progressUpdates.length).toBe(1);
      expect(progressUpdates[0].currentPositionMs).toBe(0);

      // Seek updates position & notifies progress
      controller.seek(45000);

      expect(progressUpdates.length).toBe(2);
      expect(progressUpdates[1].currentPositionMs).toBe(45000);
      expect(progressUpdates[1].progressRatio).toBeCloseTo(45000 / 180000, 2);

      unsubscribe();
      controller.destroy();
    });

    it('synchronizes track favorite status across playback state reactively', () => {
      const controller = new PlaybackController([dummyTrack1], 0);
      let observedState = controller.getState();

      const unsubscribe = controller.subscribe((state) => {
        observedState = state;
      });

      expect(observedState.currentTrack?.isLiked).toBe(false);

      // User likes the currently playing track
      controller.updateTrackLikeStatus('track-1', true);

      expect(observedState.currentTrack?.isLiked).toBe(true);
      expect(controller.getState().currentTrack?.isLiked).toBe(true);

      // User unlikes the track
      controller.updateTrackLikeStatus('track-1', false);

      expect(observedState.currentTrack?.isLiked).toBe(false);

      unsubscribe();
      controller.destroy();
    });

    it('resynchronizes playback position on visibility change when tab is refocused', () => {
      const controller = new PlaybackController([dummyTrack1], 0);

      // Simulate playing state
      (controller as any).state.isPlaying = true;
      (controller as any).audioEngine.getCurrentPositionMs = vi.fn().mockReturnValue(72000);
      (controller as any).audioEngine.getDurationMs = vi.fn().mockReturnValue(180000);

      let notifiedPosition = 0;
      controller.subscribeProgress((p) => {
        notifiedPosition = p.currentPositionMs;
      });

      // Trigger visibility change
      (controller as any).handleVisibilityChange();

      expect(controller.getState().currentPositionMs).toBe(72000);
      expect(notifiedPosition).toBe(72000);

      controller.destroy();
    });
  });

  describe('P0 — Lyrics Synchronization & Active Line Tracking', () => {
    const mockSyncedLyrics: SyncedLyricLine[] = [
      { timeMs: 5000, text: 'First line under starlight' },
      { timeMs: 15000, text: 'Second line across the crimson sky' },
      { timeMs: 30000, text: 'Chorus begins with thunder' },
      { timeMs: 55000, text: 'Outro fades into quiet midnight' }
    ];

    it('returns -1 before the first lyric starts', () => {
      const activeIdx = LrcParser.findActiveLyricIndex(mockSyncedLyrics, 2000);
      expect(activeIdx).toBe(-1);
    });

    it('identifies exact lyric line index during continuous playback time advancement', () => {
      // At 5000ms: first line active
      expect(LrcParser.findActiveLyricIndex(mockSyncedLyrics, 5000)).toBe(0);

      // Between 5000ms and 15000ms: still first line
      expect(LrcParser.findActiveLyricIndex(mockSyncedLyrics, 12000)).toBe(0);

      // At 15000ms: second line active
      expect(LrcParser.findActiveLyricIndex(mockSyncedLyrics, 15000)).toBe(1);

      // At 35000ms: chorus line (idx 2) active
      expect(LrcParser.findActiveLyricIndex(mockSyncedLyrics, 35000)).toBe(2);

      // Past the last lyric line: stays on last line (idx 3)
      expect(LrcParser.findActiveLyricIndex(mockSyncedLyrics, 80000)).toBe(3);
    });
  });

  describe('P2 — Compact Sidebar Display Preference Persistence', () => {
    it('provides default sidebarCompact setting as false', async () => {
      const settings = await settingsRepository.getSettings();
      expect(settings.sidebarCompact).toBe(false);
    });

    it('persists and retrieves updated sidebarCompact state', async () => {
      await settingsRepository.saveSetting('sidebarCompact', true);
      const updated = await settingsRepository.getSettings();
      expect(updated.sidebarCompact).toBe(true);

      // Toggle back to false
      await settingsRepository.saveSetting('sidebarCompact', false);
      const restored = await settingsRepository.getSettings();
      expect(restored.sidebarCompact).toBe(false);
    });
  });
});
