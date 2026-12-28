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

  it('reports code 4 errors without redundant same-URL crossOrigin retry', () => {
    mockAudio.error = { code: 4 /* MEDIA_ERR_SRC_NOT_SUPPORTED */, message: 'Format error' };
    engine.load('https://example.com/cors-test.mp3', false);
    
    // Old same-URL retry with crossOrigin=null is removed; error is dispatched directly
    mockAudio.dispatchEvent('error');
    expect(mockAudio.crossOrigin).toBe('anonymous');
    expect(callbacks.onError).toHaveBeenCalledWith('Audio format or stream URL is not supported by this browser');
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

  describe('Slice 1.2 — Position Restoration & Lifecycle Suite', () => {
    class AsyncMockAudioElement {
      public src = '';
      public crossOrigin: string | null = null;
      public currentTime = 0;
      public duration = 180;
      public volume = 1;
      public muted = false;
      public paused = true;
      public ended = false;
      public readyState = 0;
      public seeking = false;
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

      getListenerCount(event: string): number {
        return this.listeners[event]?.length || 0;
      }

      dispatchEvent(event: string) {
        this.listeners[event]?.slice().forEach(cb => cb());
      }

      load() {
        setTimeout(() => {
          this.readyState = 4;
          this.dispatchEvent('loadedmetadata');
          this.dispatchEvent('canplay');
        }, 10);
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

    it('Metadata is awaited before seeking', async () => {
      const asyncAudio = new AsyncMockAudioElement();
      const constructorSpy = vi.fn(function () { return asyncAudio; });
      vi.stubGlobal('Audio', constructorSpy);

      const localEngine = new AudioEngine();
      let seekAttemptedBeforeMetadata = false;

      Object.defineProperty(asyncAudio, 'currentTime', {
        set: (val: number) => {
          if (asyncAudio.readyState < 1) {
            seekAttemptedBeforeMetadata = true;
          }
          (asyncAudio as any)._currentTime = val;
          asyncAudio.dispatchEvent('seeked');
        },
        get: () => (asyncAudio as any)._currentTime || 0
      });

      await localEngine.loadAtPosition('https://example.com/test.mp3', 45000, true);

      expect(seekAttemptedBeforeMetadata).toBe(false);
      expect((asyncAudio as any)._currentTime).toBe(45);
      localEngine.destroy();
    });

    it('Playback starts only after the requested position is restored', async () => {
      const asyncAudio = new AsyncMockAudioElement();
      vi.stubGlobal('Audio', vi.fn(function () { return asyncAudio; }));

      const localEngine = new AudioEngine();
      let playPositionAtPlayCall = -1;

      Object.defineProperty(asyncAudio, 'currentTime', {
        set: (val: number) => {
          (asyncAudio as any)._currentTime = val;
          setTimeout(() => asyncAudio.dispatchEvent('seeked'), 10);
        },
        get: () => (asyncAudio as any)._currentTime || 0
      });

      const originalPlay = asyncAudio.play.bind(asyncAudio);
      asyncAudio.play = async () => {
        playPositionAtPlayCall = asyncAudio.currentTime;
        return originalPlay();
      };

      await localEngine.loadAtPosition('https://example.com/test.mp3', 60000, true);

      expect(playPositionAtPlayCall).toBe(60);
      expect(asyncAudio.paused).toBe(false);
      localEngine.destroy();
    });

    it('Paused recovery remains paused', async () => {
      const asyncAudio = new AsyncMockAudioElement();
      vi.stubGlobal('Audio', vi.fn(function () { return asyncAudio; }));

      const localEngine = new AudioEngine();
      const playSpy = vi.spyOn(asyncAudio, 'play');
      const pauseSpy = vi.spyOn(asyncAudio, 'pause');

      await localEngine.loadAtPosition('https://example.com/test.mp3', 30000, false);

      expect(playSpy).not.toHaveBeenCalled();
      expect(pauseSpy).toHaveBeenCalled();
      expect(asyncAudio.paused).toBe(true);
      localEngine.destroy();
    });

    it('Cancellation and source replacement clean up listeners', async () => {
      const asyncAudio = new AsyncMockAudioElement();
      vi.stubGlobal('Audio', vi.fn(function () { return asyncAudio; }));

      const localEngine = new AudioEngine();

      const firstLoad = localEngine.loadAtPosition('https://example.com/first.mp3', 30000, true);
      const secondLoad = localEngine.loadAtPosition('https://example.com/second.mp3', 10000, true);

      await Promise.all([firstLoad, secondLoad]);

      expect(asyncAudio.getListenerCount('seeked')).toBe(0);
      localEngine.destroy();
    });

    it('Superseded zero-position load operations cannot trigger stale playback actions', async () => {
      const asyncAudio = new AsyncMockAudioElement();
      vi.stubGlobal('Audio', vi.fn(function () { return asyncAudio; }));

      const onErrorMock = vi.fn();
      const localEngine = new AudioEngine({
        onTimeUpdate: vi.fn(),
        onDurationChange: vi.fn(),
        onPlay: vi.fn(),
        onPause: vi.fn(),
        onBuffering: vi.fn(),
        onEnded: vi.fn(),
        onError: onErrorMock
      });

      // Load 1 is slow to play (autoplay = true)
      let resolvePlay1: () => void;
      const playPromise1 = new Promise<void>((res) => { resolvePlay1 = res; });
      let playCalls = 0;
      asyncAudio.play = async () => {
        playCalls++;
        if (playCalls === 1) {
          await playPromise1;
          if (asyncAudio.paused) {
            // Emulate browser behavior: play request interrupted by pause() throws AbortError
            const err = new Error('The play() request was interrupted by a call to pause()');
            err.name = 'AbortError';
            throw err;
          }
        }
        asyncAudio.paused = false;
      };

      const load1 = localEngine.loadAtPosition('https://example.com/first.mp3', 0, true);

      // Load 2 supersedes load 1 with autoPlay = false (user paused / wanted paused load)
      const load2 = localEngine.loadAtPosition('https://example.com/second.mp3', 0, false);

      // Load 1 finishes in background after being superseded
      resolvePlay1!();
      await Promise.all([load1, load2]);

      // Load 2 (paused) must be the authoritative final state; load 1 must not have unpaused it
      expect(asyncAudio.src).toBe('https://example.com/second.mp3');
      expect(asyncAudio.paused).toBe(true);
      expect(onErrorMock).not.toHaveBeenCalled();

      localEngine.destroy();
    });

    it('Superseded play failures suppress callbacks and do not propagate errors', async () => {
      const asyncAudio = new AsyncMockAudioElement();
      vi.stubGlobal('Audio', vi.fn(function () { return asyncAudio; }));

      const onErrorMock = vi.fn();
      const localEngine = new AudioEngine({
        onTimeUpdate: vi.fn(),
        onDurationChange: vi.fn(),
        onPlay: vi.fn(),
        onPause: vi.fn(),
        onBuffering: vi.fn(),
        onEnded: vi.fn(),
        onError: onErrorMock
      });

      let rejectPlay1: (err: any) => void;
      const playPromise1 = new Promise<void>((_, rej) => { rejectPlay1 = rej; });

      let playCalls = 0;
      asyncAudio.play = async () => {
        playCalls++;
        if (playCalls === 1) {
          return playPromise1;
        }
        asyncAudio.paused = false;
      };

      // Load 1 initiates play
      const load1 = localEngine.loadAtPosition('https://example.com/first.mp3', 0, true);

      // Load 2 supersedes load 1 immediately
      const load2 = localEngine.loadAtPosition('https://example.com/second.mp3', 0, true);

      // Load 1's play throws an error (e.g. Aborted / cancelled by browser)
      rejectPlay1!(new Error('MediaElement play was interrupted'));

      await Promise.all([load1, load2]);

      // Error from superseded operation 1 must be suppressed
      expect(onErrorMock).not.toHaveBeenCalled();
      localEngine.destroy();
    });

    it('Seek timeout rejects with error if seek never completes and does not autoplay', async () => {
      vi.useFakeTimers();
      const asyncAudio = new AsyncMockAudioElement();
      vi.stubGlobal('Audio', vi.fn(function () { return asyncAudio; }));

      const localEngine = new AudioEngine();
      const playSpy = vi.spyOn(asyncAudio, 'play');

      // Audio is seeking and never dispatches seeked
      asyncAudio.seeking = true;

      const loadPromise = localEngine.loadAtPosition('https://example.com/test.mp3', 45000, true);

      // Fast forward past metadata ready (10ms)
      await vi.advanceTimersByTimeAsync(20);

      // Fast forward past seek timeout (5000ms)
      const expectPromise = expect(loadPromise).rejects.toThrow('Audio seek timed out');
      await vi.advanceTimersByTimeAsync(5000);
      await expectPromise;

      expect(playSpy).not.toHaveBeenCalled();
      localEngine.destroy();
      vi.useRealTimers();
    });

    it('Seek timeout rejects if audio element remains at wrong position', async () => {
      vi.useFakeTimers();
      const asyncAudio = new AsyncMockAudioElement();
      vi.stubGlobal('Audio', vi.fn(function () { return asyncAudio; }));

      const localEngine = new AudioEngine();
      const playSpy = vi.spyOn(asyncAudio, 'play');

      // Audio is not seeking, but currentTime fails to update to targetSeconds (45)
      asyncAudio.seeking = false;
      asyncAudio.currentTime = 0;

      // Prevent currentTime setter from setting targetSeconds
      Object.defineProperty(asyncAudio, 'currentTime', {
        set: () => {},
        get: () => 0
      });

      const loadPromise = localEngine.loadAtPosition('https://example.com/test.mp3', 45000, true);
      await vi.advanceTimersByTimeAsync(20);

      const expectPromise = expect(loadPromise).rejects.toThrow('Audio seek timed out');
      await vi.advanceTimersByTimeAsync(5000);
      await expectPromise;

      expect(playSpy).not.toHaveBeenCalled();
      localEngine.destroy();
      vi.useRealTimers();
    });

    it('Successful seek still proceeds to playback', async () => {
      const asyncAudio = new AsyncMockAudioElement();
      vi.stubGlobal('Audio', vi.fn(function () { return asyncAudio; }));

      const localEngine = new AudioEngine();
      const playSpy = vi.spyOn(asyncAudio, 'play');

      Object.defineProperty(asyncAudio, 'currentTime', {
        set: (val: number) => {
          (asyncAudio as any)._currentTime = val;
          asyncAudio.seeking = false;
          setTimeout(() => asyncAudio.dispatchEvent('seeked'), 10);
        },
        get: () => (asyncAudio as any)._currentTime || 0
      });

      await localEngine.loadAtPosition('https://example.com/test.mp3', 45000, true);

      expect((asyncAudio as any)._currentTime).toBe(45);
      expect(playSpy).toHaveBeenCalled();
      expect(asyncAudio.paused).toBe(false);
      localEngine.destroy();
    });

    it('Aborting or superseding a seek does not trigger playback', async () => {
      const asyncAudio = new AsyncMockAudioElement();
      vi.stubGlobal('Audio', vi.fn(function () { return asyncAudio; }));

      const localEngine = new AudioEngine();
      const playSpy = vi.spyOn(asyncAudio, 'play');

      // Seek on load 1 never completes
      asyncAudio.seeking = true;
      const load1 = localEngine.loadAtPosition('https://example.com/first.mp3', 45000, true);

      // Load 2 supersedes load 1 with autoPlay = false
      const load2 = localEngine.loadAtPosition('https://example.com/second.mp3', 0, false);

      await Promise.all([load1, load2]);

      expect(playSpy).not.toHaveBeenCalled();
      expect(asyncAudio.paused).toBe(true);
      localEngine.destroy();
    });

    it('Older successful play request cannot leave a newer paused load playing', async () => {
      const asyncAudio = new AsyncMockAudioElement();
      vi.stubGlobal('Audio', vi.fn(function () { return asyncAudio; }));

      const localEngine = new AudioEngine();

      let resolvePlay1: () => void;
      const playPromise1 = new Promise<void>((res) => { resolvePlay1 = res; });
      let playCalls = 0;
      asyncAudio.play = async () => {
        playCalls++;
        if (playCalls === 1) {
          await playPromise1;
        }
        asyncAudio.paused = false;
      };

      // Load 1 initiates play
      const load1 = localEngine.loadAtPosition('https://example.com/first.mp3', 0, true);

      // Load 2 supersedes load 1 with autoPlay = false (paused)
      const load2 = localEngine.loadAtPosition('https://example.com/second.mp3', 0, false);

      // Load 1's play resolves successfully afterward
      resolvePlay1!();
      await Promise.all([load1, load2]);

      // Crucial: Load 1's successful resolution must NOT leave audio playing!
      expect(asyncAudio.src).toBe('https://example.com/second.mp3');
      expect(asyncAudio.paused).toBe(true);
      localEngine.destroy();
    });

    it('Newer intentional autoplay operation is not accidentally paused by stale cleanup', async () => {
      const asyncAudio = new AsyncMockAudioElement();
      vi.stubGlobal('Audio', vi.fn(function () { return asyncAudio; }));

      const localEngine = new AudioEngine();

      let resolvePlay1: () => void;
      const playPromise1 = new Promise<void>((res) => { resolvePlay1 = res; });
      let playCalls = 0;
      asyncAudio.play = async () => {
        playCalls++;
        if (playCalls === 1) {
          await playPromise1;
        }
        asyncAudio.paused = false;
      };

      // Load 1 initiates play
      const load1 = localEngine.loadAtPosition('https://example.com/first.mp3', 0, true);

      // Load 2 supersedes load 1 with autoPlay = true (autoplay desired)
      const load2 = localEngine.loadAtPosition('https://example.com/second.mp3', 0, true);

      // Load 1's play resolves successfully
      resolvePlay1!();
      await Promise.all([load1, load2]);

      // Crucial: Load 2's intentional autoplay is preserved
      expect(asyncAudio.src).toBe('https://example.com/second.mp3');
      expect(asyncAudio.paused).toBe(false);
      localEngine.destroy();
    });
  });

  describe('Slice 1.3 — Playback-Intent Race Condition Regression Suite', () => {
    class ControllableAudioElement {
      public src = '';
      public crossOrigin: string | null = null;
      public currentTime = 0;
      public duration = 180;
      public volume = 1;
      public muted = false;
      public paused = true;
      public ended = false;
      public readyState = 0;
      public seeking = false;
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
        this.listeners[event]?.slice().forEach(cb => cb());
      }

      load() {
        // Controlled externally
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

    it('1. start load with autoplay enabled, hold metadata pending, call pause(), then release metadata -> playback does not start', async () => {
      const audio = new ControllableAudioElement();
      vi.stubGlobal('Audio', vi.fn(function () { return audio; }));

      const localEngine = new AudioEngine();
      const playSpy = vi.spyOn(audio, 'play');

      // Start load with autoplay = true, target 45s
      const loadPromise = localEngine.loadAtPosition('https://example.com/hold-meta.mp3', 45000, true);

      // Metadata is still pending (readyState = 0)
      expect(audio.readyState).toBe(0);

      // User pauses while metadata is loading
      localEngine.pause();

      // Release metadata
      audio.readyState = 4;
      audio.dispatchEvent('loadedmetadata');
      audio.dispatchEvent('canplay');

      // Release seek
      audio.currentTime = 45;
      audio.dispatchEvent('seeked');

      await loadPromise;

      // Playback must not have started
      expect(playSpy).not.toHaveBeenCalled();
      expect(audio.paused).toBe(true);
      localEngine.destroy();
    });

    it('2. start load with autoplay enabled, hold seek completion pending, call pause(), then release seek -> playback does not start', async () => {
      const audio = new ControllableAudioElement();
      vi.stubGlobal('Audio', vi.fn(function () { return audio; }));

      const localEngine = new AudioEngine();
      const playSpy = vi.spyOn(audio, 'play');

      // Metadata is ready immediately, but seeking stays pending
      audio.load = () => {
        audio.readyState = 4;
        audio.dispatchEvent('loadedmetadata');
      };

      Object.defineProperty(audio, 'currentTime', {
        set: (val: number) => {
          (audio as any)._currentTime = val;
          audio.seeking = true;
        },
        get: () => (audio as any)._currentTime || 0
      });

      const loadPromise = localEngine.loadAtPosition('https://example.com/hold-seek.mp3', 30000, true);

      // Give event loop a tick to enter seek wait
      await new Promise(r => setTimeout(r, 10));

      // User pauses while seeking is pending
      localEngine.pause();

      // Release seek
      audio.seeking = false;
      audio.dispatchEvent('seeked');

      await loadPromise;

      expect(playSpy).not.toHaveBeenCalled();
      expect(audio.paused).toBe(true);
      localEngine.destroy();
    });

    it('3. pause while HTMLAudioElement.play() is pending, resolve old play promise -> playback remains paused', async () => {
      const audio = new ControllableAudioElement();
      vi.stubGlobal('Audio', vi.fn(function () { return audio; }));

      const localEngine = new AudioEngine();

      let resolvePendingPlay: () => void;
      const pendingPlayPromise = new Promise<void>((res) => { resolvePendingPlay = res; });

      audio.play = async () => {
        await pendingPlayPromise;
        audio.paused = false;
      };

      // Load at position 0 with autoplay = true
      const loadPromise = localEngine.loadAtPosition('https://example.com/play-pending.mp3', 0, true);

      // User pauses while HTMLAudioElement.play() is waiting
      localEngine.pause();

      // Resolve the pending play promise
      resolvePendingPlay!();
      await loadPromise;

      // The pause intent must win; audio element must be forced to paused
      expect(audio.paused).toBe(true);
      localEngine.destroy();
    });

    it('4. verify an explicit later play() still starts playback', async () => {
      const audio = new ControllableAudioElement();
      vi.stubGlobal('Audio', vi.fn(function () { return audio; }));

      const localEngine = new AudioEngine();

      // Load paused initially
      await localEngine.loadAtPosition('https://example.com/later-play.mp3', 0, false);
      expect(audio.paused).toBe(true);

      // Explicit later play
      await localEngine.play();
      expect(audio.paused).toBe(false);
      localEngine.destroy();
    });

    it('5. verify an older paused operation cannot interrupt a newer intentional autoplay operation', async () => {
      const audio = new ControllableAudioElement();
      vi.stubGlobal('Audio', vi.fn(function () { return audio; }));

      const localEngine = new AudioEngine();

      let resolvePlay1: () => void;
      const play1Promise = new Promise<void>((res) => { resolvePlay1 = res; });
      let playCalls = 0;

      audio.play = async () => {
        playCalls++;
        if (playCalls === 1) {
          await play1Promise;
        }
        audio.paused = false;
      };

      // Load 1 starts with autoplay = true
      const load1 = localEngine.loadAtPosition('https://example.com/op1.mp3', 0, true);

      // User pauses load 1
      localEngine.pause();

      // User starts load 2 with intentional autoplay = true
      const load2 = localEngine.loadAtPosition('https://example.com/op2.mp3', 0, true);

      // Load 1 finishes after load 2 was started
      resolvePlay1!();
      await Promise.all([load1, load2]);

      // Load 2 must be active and playing!
      expect(audio.src).toBe('https://example.com/op2.mp3');
      expect(audio.paused).toBe(false);
      localEngine.destroy();
    });
  });
});
