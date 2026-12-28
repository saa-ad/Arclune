import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { PlaybackController } from '../services/player/PlaybackController';
import { Track } from '../types';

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

describe('PlaybackPositionPreservation Suite', () => {
  let mockAudio: MockAudioElement;
  let mockSessionStorage: {
    store: Record<string, string>;
    getItem: (key: string) => string | null;
    setItem: (key: string, val: string) => void;
    removeItem: (key: string) => void;
    clear: () => void;
  };

  const sampleTrack: Track = {
    id: 'track-restore-1',
    title: 'Restored Song',
    artist: 'Artist',
    album: 'Album',
    durationMs: 200000,
    provider: 'jiosaavn',
    providerTrackId: 'restore-1'
  };

  beforeEach(() => {
    mockAudio = new MockAudioElement();
    const MockAudioConstructor = vi.fn(function () {
      return mockAudio;
    });
    vi.stubGlobal('Audio', MockAudioConstructor);

    mockSessionStorage = {
      store: {},
      getItem: (key: string) => mockSessionStorage.store[key] || null,
      setItem: (key: string, val: string) => {
        mockSessionStorage.store[key] = String(val);
      },
      removeItem: (key: string) => {
        delete mockSessionStorage.store[key];
      },
      clear: () => {
        mockSessionStorage.store = {};
      }
    };

    vi.stubGlobal('sessionStorage', mockSessionStorage);
    vi.stubGlobal('window', {
      sessionStorage: mockSessionStorage,
      localStorage: mockSessionStorage,
      document: {
        visibilityState: 'visible',
        addEventListener: vi.fn(),
        removeEventListener: vi.fn(),
        dispatchEvent: vi.fn()
      }
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it('1. resumes restored session from idle at exact saved position', async () => {
    const savedSession = {
      currentTrack: sampleTrack,
      queue: [],
      history: [],
      currentPositionMs: 42000,
      volume: 0.8,
      isMuted: false,
      repeat: 'off',
      shuffle: false
    };
    mockSessionStorage.store['arclune_playback_session'] = JSON.stringify(savedSession);

    const resolver = vi.fn().mockResolvedValue({
      ...sampleTrack,
      streamUri: 'https://aac.saavncdn.com/fresh-stream.mp4'
    });

    const controller = new PlaybackController([], 0, resolver);
    expect(controller.getState().status).toBe('idle');
    expect(controller.getState().currentPositionMs).toBe(42000);

    const audioEngine = (controller as any).audioEngine;
    const loadAtPositionSpy = vi.spyOn(audioEngine, 'loadAtPosition');

    await controller.play();

    expect(resolver).toHaveBeenCalledWith(expect.objectContaining({ id: 'track-restore-1' }));
    expect(loadAtPositionSpy).toHaveBeenCalledWith(
      'https://aac.saavncdn.com/fresh-stream.mp4',
      42000,
      true
    );

    controller.destroy();
  });

  it('2. playing a new track always starts at position 0, resetting restored position', async () => {
    const newTrack: Track = {
      id: 'track-new-2',
      title: 'New Song',
      artist: 'New Artist',
      album: 'New Album',
      durationMs: 180000,
      provider: 'jiosaavn'
    };

    const resolver = vi.fn().mockImplementation((t: Track) => Promise.resolve({
      ...t,
      streamUri: `https://stream.example.com/${t.id}.mp4`
    }));

    const controller = new PlaybackController([sampleTrack], 0, resolver);
    const audioEngine = (controller as any).audioEngine;
    const loadAtPositionSpy = vi.spyOn(audioEngine, 'loadAtPosition');
    const loadSpy = vi.spyOn(audioEngine, 'load');

    await controller.playTrack(newTrack);

    expect(controller.getState().currentPositionMs).toBe(0);
    // When initialPositionMs is 0, load() is called (or loadAtPosition with 0)
    if (loadSpy.mock.calls.length > 0) {
      expect(loadSpy).toHaveBeenCalledWith('https://stream.example.com/track-new-2.mp4', true);
    } else {
      expect(loadAtPositionSpy).toHaveBeenCalledWith(
        'https://stream.example.com/track-new-2.mp4',
        0,
        true
      );
    }

    controller.destroy();
  });

  it('3. advancing queue via skipNext starts next track at position 0', async () => {
    const track1: Track = { ...sampleTrack, id: 't1' };
    const track2: Track = { ...sampleTrack, id: 't2' };

    const resolver = vi.fn().mockImplementation((t: Track) => Promise.resolve({
      ...t,
      streamUri: `https://stream.example.com/${t.id}.mp4`
    }));

    const controller = new PlaybackController([track1, track2], 0, resolver);
    const audioEngine = (controller as any).audioEngine;
    const loadSpy = vi.spyOn(audioEngine, 'load');

    await controller.playTrack(track1);
    loadSpy.mockClear();

    await controller.skipNext();

    expect(controller.getState().currentTrack?.id).toBe('t2');
    expect(controller.getState().currentPositionMs).toBe(0);

    controller.destroy();
  });

  it('4. stream error recovery preserves exact playback position at interruption', async () => {
    const resolver = vi.fn().mockResolvedValue({
      ...sampleTrack,
      streamUri: 'https://aac.saavncdn.com/initial.mp4'
    });

    const recoveryResolver = vi.fn().mockResolvedValue({
      ...sampleTrack,
      streamUri: 'https://aac.saavncdn.com/recovered.mp4'
    });

    const controller = new PlaybackController([sampleTrack], 0, resolver, recoveryResolver);
    await controller.playTrack(sampleTrack);

    // Simulate playback progressed to 35,000ms
    (controller as any).state.currentPositionMs = 35000;

    const audioEngine = (controller as any).audioEngine;
    const loadAtPositionSpy = vi.spyOn(audioEngine, 'loadAtPosition');

    // Simulate audio engine error mid-stream
    await (controller as any).handleError('MEDIA_ERR_NETWORK');

    expect(recoveryResolver).toHaveBeenCalled();
    expect(loadAtPositionSpy).toHaveBeenCalledWith(
      'https://aac.saavncdn.com/recovered.mp4',
      35000,
      true
    );

    controller.destroy();
  });

  it('5. respects user pause intent if paused while dynamic resolver is in-flight', async () => {
    let resolveTrack: (t: Track) => void;
    const pendingResolver = new Promise<Track>((resolve) => {
      resolveTrack = resolve;
    });

    const resolver = vi.fn().mockImplementation(() => pendingResolver);
    const controller = new PlaybackController([sampleTrack], 0, resolver);
    const audioEngine = (controller as any).audioEngine;
    const pauseSpy = vi.spyOn(audioEngine, 'pause');

    // Start playback
    const playPromise = controller.play();

    // User immediately presses pause while resolution is pending
    controller.pause();
    expect((controller as any).userWantsPlayback).toBe(false);

    // Resolver completes
    resolveTrack!({
      ...sampleTrack,
      streamUri: 'https://aac.saavncdn.com/delayed.mp4'
    });

    await playPromise;

    // Must finish in paused state, not playing
    expect(pauseSpy).toHaveBeenCalled();
    expect(controller.getState().isPlaying).toBe(false);
    expect(controller.getState().status).toBe('paused');

    controller.destroy();
  });
});
