import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { AudioEngine } from '../services/player/AudioEngine';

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

describe('AudioEngine', () => {
  let engine: AudioEngine;
  let mockAudio: MockAudioElement;
  let callbacks: any;

  beforeEach(() => {
    mockAudio = new MockAudioElement();
    const MockAudioConstructor = vi.fn(function () {
      return mockAudio;
    });
    vi.stubGlobal('Audio', MockAudioConstructor);

    callbacks = {
      onTimeUpdate: vi.fn(),
      onDurationChange: vi.fn(),
      onPlay: vi.fn(),
      onPause: vi.fn(),
      onBuffering: vi.fn(),
      onEnded: vi.fn(),
      onError: vi.fn()
    };

    engine = new AudioEngine(callbacks);
  });

  afterEach(() => {
    engine.destroy();
    vi.restoreAllMocks();
  });

  it('initializes HTMLAudioElement with crossOrigin=anonymous', () => {
    expect(mockAudio.crossOrigin).toBe('anonymous');
  });

  it('loads audio source and dispatches play', async () => {
    await engine.load('https://example.com/test.mp3', true);
    expect(mockAudio.src).toBe('https://example.com/test.mp3');
    expect(callbacks.onPlay).toHaveBeenCalled();
  });

  it('pauses audio cleanly', () => {
    engine.pause();
    expect(mockAudio.paused).toBe(true);
    expect(callbacks.onPause).toHaveBeenCalled();
  });

  it('seeks to target position in milliseconds', () => {
    engine.seek(45000);
    expect(mockAudio.currentTime).toBe(45);
  });

  it('adjusts volume and clamps within 0.0 and 1.0', () => {
    engine.setVolume(0.65);
    expect(mockAudio.volume).toBe(0.65);

    engine.setVolume(1.5);
    expect(mockAudio.volume).toBe(1.0);

    engine.setVolume(-0.2);
    expect(mockAudio.volume).toBe(0);
  });

  it('controls mute state', () => {
    engine.setMuted(true);
    expect(mockAudio.muted).toBe(true);

    engine.setMuted(false);
    expect(mockAudio.muted).toBe(false);
  });

  it('forwards timeupdate events to callback', () => {
    mockAudio.currentTime = 12.5;
    mockAudio.dispatchEvent('timeupdate');
    expect(callbacks.onTimeUpdate).toHaveBeenCalledWith(12500);
  });

  it('forwards durationchange events to callback', () => {
    mockAudio.duration = 210;
    mockAudio.dispatchEvent('durationchange');
    expect(callbacks.onDurationChange).toHaveBeenCalledWith(210000);
  });

  it('handles buffering state changes', () => {
    mockAudio.dispatchEvent('waiting');
    expect(callbacks.onBuffering).toHaveBeenCalledWith(true);

    mockAudio.dispatchEvent('canplay');
    expect(callbacks.onBuffering).toHaveBeenCalledWith(false);
  });

  it('forwards onEnded callback when track finishes', () => {
    mockAudio.dispatchEvent('ended');
    expect(callbacks.onEnded).toHaveBeenCalled();
  });

  it('reports errors and attempts recovery when crossOrigin fails', () => {
    mockAudio.error = { code: 4 /* MEDIA_ERR_SRC_NOT_SUPPORTED */, message: 'Format error' };
    engine.load('https://example.com/cors-test.mp3', false);
    
    // First error with crossOrigin=anonymous triggers reload with crossOrigin=null
    mockAudio.dispatchEvent('error');
    expect(mockAudio.crossOrigin).toBeNull();
  });

  it('preloads into standby deck and performs seamless dual-deck handoff', async () => {
    // Deck 1 starts with track A
    await engine.load('https://example.com/songA.mp3', true);
    expect(mockAudio.src).toBe('https://example.com/songA.mp3');

    // Deck 2 preloads track B
    engine.preloadTrack('https://example.com/songB.mp3');
    expect(engine.hasPreloadedTrack('https://example.com/songB.mp3')).toBe(true);

    // Handoff to preloaded deck
    const success = await engine.handoffToPreloaded();
    expect(success).toBe(true);
    expect(engine.hasPreloadedTrack('https://example.com/songB.mp3')).toBe(false);
  });
});
