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

const sampleTracks: Track[] = [
  {
    id: 'track-1',
    title: 'First Track',
    artist: 'Artist 1',
    album: 'Album 1',
    durationMs: 180000,
    playbackType: 'full',
    streamUri: 'https://example.com/1.mp3'
  },
  {
    id: 'track-2',
    title: 'Second Track',
    artist: 'Artist 2',
    album: 'Album 2',
    durationMs: 200000,
    playbackType: 'full',
    streamUri: 'https://example.com/2.mp3'
  },
  {
    id: 'track-3',
    title: 'Preview Track',
    artist: 'Artist 3',
    album: 'Album 3',
    durationMs: 30000,
    playbackType: 'preview',
    previewUrl: 'https://example.com/3-preview.m4a'
  },
  {
    id: 'track-no-stream',
    title: 'Broken Track',
    artist: 'Artist 4',
    album: 'Album 4',
    durationMs: 240000,
    playbackType: 'none'
  }
];

describe('PlaybackController', () => {
  let controller: PlaybackController;
  let mockAudio: MockAudioElement;

  beforeEach(() => {
    mockAudio = new MockAudioElement();
    const MockAudioConstructor = vi.fn(function () {
      return mockAudio;
    });
    vi.stubGlobal('Audio', MockAudioConstructor);
    controller = new PlaybackController(sampleTracks, 0);
  });

  afterEach(() => {
    controller.destroy();
    vi.restoreAllMocks();
  });

  it('initializes with first track and idle status', () => {
    const state = controller.getState();
    expect(state.currentTrack?.id).toBe('track-1');
    expect(state.status).toBe('idle');
    expect(state.isPlaying).toBe(false);
    expect(state.volume).toBe(0.8);
    expect(state.isMuted).toBe(false);
    expect(state.shuffle).toBe(false);
    expect(state.repeatMode).toBe('off');
  });

  it('notifies state subscribers when state updates', async () => {
    const listener = vi.fn();
    const unsub = controller.subscribe(listener);

    // Initial notification
    expect(listener).toHaveBeenCalledWith(expect.objectContaining({ currentTrack: sampleTracks[0] }));

    await controller.playTrack(sampleTracks[1]);
    expect(listener).toHaveBeenCalledWith(expect.objectContaining({
      currentTrack: sampleTracks[1],
      isPlaying: true,
      status: 'playing'
    }));

    unsub();
  });

  it('plays and pauses playback cleanly', async () => {
    await controller.play();
    expect(controller.getState().isPlaying).toBe(true);
    expect(controller.getState().status).toBe('playing');

    controller.pause();
    expect(controller.getState().isPlaying).toBe(false);
    expect(controller.getState().status).toBe('paused');
  });

  it('handles track without audio stream gracefully without crash', async () => {
    await controller.playTrack(sampleTracks[3]);
    const state = controller.getState();
    expect(state.status).toBe('error');
    expect(state.isPlaying).toBe(false);
    expect(state.error).toContain('No audio stream available');
  });

  it('skips to next track in queue', async () => {
    await controller.skipNext();
    expect(controller.getState().currentTrack?.id).toBe('track-2');
    expect(controller.getState().isPlaying).toBe(true);
  });

  it('handles skipPrevious: restarts track if > 3s, or goes to previous if <= 3s', async () => {
    await controller.playTrack(sampleTracks[0]);
    await controller.skipNext(); // now on track-2
    expect(controller.getState().currentTrack?.id).toBe('track-2');

    // Simulate current position at 15s (> 3s)
    mockAudio.currentTime = 15;
    mockAudio.dispatchEvent('timeupdate');
    await controller.skipPrevious();
    // Should stay on track-2 and rewind to 0
    expect(controller.getState().currentTrack?.id).toBe('track-2');
    expect(mockAudio.currentTime).toBe(0);

    // Now at 0s (<= 3s), should go to previous track in history (track-1)
    await controller.skipPrevious();
    expect(controller.getState().currentTrack?.id).toBe('track-1');
  });

  it('cycles repeat mode: off -> all -> one -> off', () => {
    expect(controller.getState().repeatMode).toBe('off');

    controller.cycleRepeatMode();
    expect(controller.getState().repeatMode).toBe('all');

    controller.cycleRepeatMode();
    expect(controller.getState().repeatMode).toBe('one');

    controller.cycleRepeatMode();
    expect(controller.getState().repeatMode).toBe('off');
  });

  it('toggles shuffle mode', () => {
    expect(controller.getState().shuffle).toBe(false);

    controller.toggleShuffle();
    expect(controller.getState().shuffle).toBe(true);

    controller.toggleShuffle();
    expect(controller.getState().shuffle).toBe(false);
  });

  it('adjusts volume and mute states', () => {
    controller.setVolume(0.5);
    expect(controller.getState().volume).toBe(0.5);
    expect(controller.getState().isMuted).toBe(false);

    controller.toggleMute();
    expect(controller.getState().isMuted).toBe(true);

    controller.toggleMute();
    expect(controller.getState().isMuted).toBe(false);
    expect(controller.getState().volume).toBe(0.5);
  });

  it('notifies progress subscribers with throttled progress information', () => {
    const progressListener = vi.fn();
    const unsub = controller.subscribeProgress(progressListener);

    mockAudio.currentTime = 60;
    mockAudio.duration = 180;
    mockAudio.dispatchEvent('timeupdate');

    expect(progressListener).toHaveBeenCalledWith({
      currentPositionMs: 60000,
      durationMs: 180000,
      progressRatio: Math.min(1, 60000 / 180000)
    });

    unsub();
  });

  it('modifies queue with addToQueue, removeFromQueue, and clearQueue', () => {
    const queueListener = vi.fn();
    const unsub = controller.subscribeQueue(queueListener);

    const extraTrack: Track = {
      id: 'extra',
      title: 'Extra Track',
      artist: 'Extra Artist',
      album: 'Extra Album',
      durationMs: 150000
    };

    controller.addToQueue(extraTrack);
    expect(controller.getQueue().some(t => t.id === 'extra')).toBe(true);

    const initialLength = controller.getQueue().length;
    controller.removeFromQueue(0);
    expect(controller.getQueue().length).toBe(initialLength - 1);

    controller.clearQueue();
    expect(controller.getQueue()).toEqual([]);

    unsub();
  });

  describe('Slice 1.2 — JioSaavn Expired Stream Recovery Suite', () => {
    const jioTrack: Track = {
      id: 'jiosaavn:test-123',
      provider: 'jiosaavn',
      providerTrackId: 'test-123',
      title: 'Kesariya',
      artist: 'Arijit Singh',
      album: 'Brahmastra',
      durationMs: 240000,
      streamUri: 'https://aac.saavncdn.com/expired-kesariya_320.mp4',
      playbackType: 'full'
    };

    it('JioSaavn stale URL triggers one same-provider refresh with AbortSignal', async () => {
      const recoveryResolver = vi.fn().mockImplementation((_track: Track, signal?: AbortSignal) => {
        expect(signal).toBeInstanceOf(AbortSignal);
        expect(signal?.aborted).toBe(false);
        return Promise.resolve({
          ...jioTrack,
          streamUri: 'https://aac.saavncdn.com/fresh-kesariya_320.mp4'
        });
      });
      controller.setRecoveryResolver(recoveryResolver);

      await controller.playTrack(jioTrack);
      await (controller as any).handleError('Audio format or stream URL is not supported by this browser');

      expect(recoveryResolver).toHaveBeenCalledTimes(1);
      expect(recoveryResolver).toHaveBeenCalledWith(jioTrack, expect.any(AbortSignal));
      expect(controller.getState().currentTrack?.streamUri).toBe('https://aac.saavncdn.com/fresh-kesariya_320.mp4');
    });

    it('Refreshed track preserves original identity and metadata', async () => {
      const recoveryResolver = vi.fn().mockResolvedValue({
        id: 'different-id',
        title: 'Tampered Title',
        streamUri: 'https://aac.saavncdn.com/fresh_320.mp4'
      });
      controller.setRecoveryResolver(recoveryResolver);

      await controller.playTrack(jioTrack);
      await (controller as any).handleError('Audio format or stream URL is not supported by this browser');

      const current = controller.getState().currentTrack;
      expect(current?.id).toBe(jioTrack.id);
      expect(current?.title).toBe(jioTrack.title);
      expect(current?.artist).toBe(jioTrack.artist);
      expect(current?.album).toBe(jioTrack.album);
      expect(current?.provider).toBe('jiosaavn');
      expect(current?.streamUri).toBe('https://aac.saavncdn.com/fresh_320.mp4');
    });

    it('Queue current track is updated', async () => {
      const recoveryResolver = vi.fn().mockResolvedValue({
        ...jioTrack,
        streamUri: 'https://aac.saavncdn.com/fresh_320.mp4'
      });
      controller.setRecoveryResolver(recoveryResolver);

      await controller.playTrack(jioTrack, [jioTrack, sampleTracks[1]]);
      await (controller as any).handleError('Audio format or stream URL is not supported by this browser');

      expect((controller as any).queueManager.getCurrentTrack()?.streamUri).toBe('https://aac.saavncdn.com/fresh_320.mp4');
    });

    it('Switching tracks aborts pending recovery signal and prevents state overwrite', async () => {
      let capturedSignal: AbortSignal | undefined;
      let resolveRecovery: (t: Track) => void;
      const recoveryPromise = new Promise<Track>((res) => { resolveRecovery = res; });
      const recoveryResolver = vi.fn().mockImplementation((_track: Track, signal?: AbortSignal) => {
        capturedSignal = signal;
        return recoveryPromise;
      });
      controller.setRecoveryResolver(recoveryResolver);

      await controller.playTrack(jioTrack);
      const errorPromise = (controller as any).handleError('Audio format or stream URL is not supported by this browser');

      expect(capturedSignal).toBeDefined();
      expect(capturedSignal?.aborted).toBe(false);

      // User switches to sampleTracks[1] while recovery is pending
      await controller.playTrack(sampleTracks[1]);
      expect(capturedSignal?.aborted).toBe(true);
      expect(controller.getState().currentTrack?.id).toBe(sampleTracks[1].id);

      // Late recovery resolves in background
      resolveRecovery!({
        ...jioTrack,
        streamUri: 'https://aac.saavncdn.com/fresh_320.mp4'
      });
      await errorPromise;

      // Must remain on sampleTracks[1], stale recovery cannot overwrite
      expect(controller.getState().currentTrack?.id).toBe(sampleTracks[1].id);
      expect(mockAudio.src).toBe(sampleTracks[1].streamUri);
      expect(controller.getState().status).not.toBe('error');
    });

    it('Destroying the controller aborts pending recovery signal', async () => {
      let capturedSignal: AbortSignal | undefined;
      let resolveRecovery: (t: Track) => void;
      const recoveryPromise = new Promise<Track>((res) => { resolveRecovery = res; });
      const recoveryResolver = vi.fn().mockImplementation((_track: Track, signal?: AbortSignal) => {
        capturedSignal = signal;
        return recoveryPromise;
      });
      controller.setRecoveryResolver(recoveryResolver);

      await controller.playTrack(jioTrack);
      const errorPromise = (controller as any).handleError('Audio format or stream URL is not supported by this browser');

      expect(capturedSignal).toBeDefined();
      expect(capturedSignal?.aborted).toBe(false);

      // Controller is destroyed while recovery is pending
      controller.destroy();
      expect(capturedSignal?.aborted).toBe(true);

      resolveRecovery!({
        ...jioTrack,
        streamUri: 'https://aac.saavncdn.com/fresh_320.mp4'
      });
      await errorPromise;

      expect(controller.getState().isPlaying).toBe(false);
    });

    it('Old recovery completion cannot clear a newer recovery active state', async () => {
      let resolveRecovery1: (t: Track) => void;
      const recoveryPromise1 = new Promise<Track>((res) => { resolveRecovery1 = res; });

      let resolveRecovery2: (t: Track) => void;
      const recoveryPromise2 = new Promise<Track>((res) => { resolveRecovery2 = res; });

      let callCount = 0;
      const recoveryResolver = vi.fn().mockImplementation(() => {
        callCount++;
        if (callCount === 1) return recoveryPromise1;
        return recoveryPromise2;
      });
      controller.setRecoveryResolver(recoveryResolver);

      await controller.playTrack(jioTrack);
      // First recovery started (opId = 1)
      const errorPromise1 = (controller as any).handleError('Audio format error 1');
      expect((controller as any).activeRecoveryOpId).toBe(1);

      // Replay deliberate action to reset retriedTracks and trigger new error / recovery (opId = 2)
      await controller.playTrack(jioTrack);
      const errorPromise2 = (controller as any).handleError('Audio format error 2');
      expect((controller as any).activeRecoveryOpId).toBe(2);
      expect((controller as any).activeRecoveryPromise).not.toBeNull();

      // Recovery 1 resolves late
      resolveRecovery1!({
        ...jioTrack,
        streamUri: 'https://aac.saavncdn.com/fresh_1.mp4'
      });
      await errorPromise1;

      // Crucial: recovery 1 completion must NOT clear recovery 2's active state
      expect((controller as any).activeRecoveryOpId).toBe(2);
      expect((controller as any).activeRecoveryPromise).not.toBeNull();

      // Now recovery 2 finishes
      resolveRecovery2!({
        ...jioTrack,
        streamUri: 'https://aac.saavncdn.com/fresh_2.mp4'
      });
      await errorPromise2;

      expect(controller.getState().currentTrack?.streamUri).toBe('https://aac.saavncdn.com/fresh_2.mp4');
      expect((controller as any).activeRecoveryPromise).toBeNull();
    });

    it('Duplicate errors during recovery do not create a false terminal error', async () => {
      let resolveRecovery: (t: Track) => void;
      const recoveryPromise = new Promise<Track>((res) => { resolveRecovery = res; });
      const recoveryResolver = vi.fn().mockReturnValue(recoveryPromise);
      controller.setRecoveryResolver(recoveryResolver);

      await controller.playTrack(jioTrack);
      // Initial error fires and initiates recovery
      const errorPromise1 = (controller as any).handleError('Audio format error initial');
      expect(controller.getState().isLoading).toBe(true);
      expect(controller.getState().status).not.toBe('error');

      // Duplicate media error arrives from failing audio element while recovery is still in flight
      const errorPromise2 = (controller as any).handleError('Audio format error duplicate');
      expect(controller.getState().status).not.toBe('error');
      expect(controller.getState().error).toBeNull();

      // Now recovery resolves successfully
      resolveRecovery!({
        ...jioTrack,
        streamUri: 'https://aac.saavncdn.com/fresh-recovered.mp4'
      });
      await Promise.all([errorPromise1, errorPromise2]);

      // Player must be playing successfully, not halted at terminal error
      expect(controller.getState().status).toBe('playing');
      expect(controller.getState().error).toBeNull();
      expect(controller.getState().currentTrack?.streamUri).toBe('https://aac.saavncdn.com/fresh-recovered.mp4');
      expect(recoveryResolver).toHaveBeenCalledTimes(1);
    });

    it('Pause during recovery does not autoplay', async () => {
      let resolveRecovery: (t: Track) => void;
      const recoveryPromise = new Promise<Track>((res) => { resolveRecovery = res; });
      const recoveryResolver = vi.fn().mockReturnValue(recoveryPromise);
      controller.setRecoveryResolver(recoveryResolver);

      await controller.playTrack(jioTrack);
      const errorPromise = (controller as any).handleError('Audio format or stream URL is not supported by this browser');

      // User pauses while recovery is resolving
      controller.pause();
      expect(controller.getState().isPlaying).toBe(false);

      // Recovery finishes
      resolveRecovery!({
        ...jioTrack,
        streamUri: 'https://aac.saavncdn.com/fresh_320.mp4'
      });
      await errorPromise;

      // Track stream was refreshed, but playback remains paused
      expect(controller.getState().currentTrack?.streamUri).toBe('https://aac.saavncdn.com/fresh_320.mp4');
      expect(controller.getState().isPlaying).toBe(false);
      expect(controller.getState().status).toBe('paused');
      expect(mockAudio.paused).toBe(true);
    });

    it('A second failure does not trigger an endless retry', async () => {
      const recoveryResolver = vi.fn().mockResolvedValue({
        ...jioTrack,
        streamUri: 'https://aac.saavncdn.com/still-failing_320.mp4'
      });
      controller.setRecoveryResolver(recoveryResolver);

      await controller.playTrack(jioTrack);
      // First failure: recovery attempted
      await (controller as any).handleError('Audio format or stream URL is not supported by this browser');
      expect(recoveryResolver).toHaveBeenCalledTimes(1);

      // Second failure on the refreshed stream: must NOT retry
      await (controller as any).handleError('Audio format or stream URL is not supported by this browser');
      expect(recoveryResolver).toHaveBeenCalledTimes(1);
      expect(controller.getState().status).toBe('error');
    });

    it('Failed refresh produces a stable error state', async () => {
      const recoveryResolver = vi.fn().mockRejectedValue(new Error('Upstream JioSaavn 500 Server Error'));
      controller.setRecoveryResolver(recoveryResolver);

      await controller.playTrack(jioTrack);
      await (controller as any).handleError('Audio format or stream URL is not supported by this browser');

      expect(controller.getState().status).toBe('error');
      expect(controller.getState().isLoading).toBe(false);
      expect(controller.getState().isBuffering).toBe(false);
      expect(controller.getState().isPlaying).toBe(false);
      expect(controller.getState().error).toBe('Audio format or stream URL is not supported by this browser');
    });

    it('Non-JioSaavn tracks (Audius, Archive, Jamendo, unknown) are rejected even when generic resolver exists', async () => {
      const genericTrackResolver = vi.fn().mockResolvedValue({
        id: 'generic:resolved',
        streamUri: 'https://example.com/generic.mp3'
      });
      const recoveryResolver = vi.fn().mockResolvedValue({
        id: 'jio:resolved',
        streamUri: 'https://example.com/jio.mp3'
      });

      controller.setTrackResolver(genericTrackResolver);
      controller.setRecoveryResolver(recoveryResolver);

      const nonJioTracks: Track[] = [
        {
          id: 'audius:999',
          provider: 'audius',
          title: 'Audius Song',
          artist: 'Indie Artist',
          album: 'Single',
          durationMs: 180000,
          streamUri: 'https://audius.co/stream/999.mp3',
          playbackType: 'full'
        },
        {
          id: 'archive:777',
          provider: 'archive',
          title: 'Live Recording',
          artist: 'Grateful Dead',
          album: 'Live 1977',
          durationMs: 300000,
          streamUri: 'https://archive.org/stream/777.mp3',
          playbackType: 'full'
        },
        {
          id: 'jamendo:555',
          provider: 'jamendo',
          title: 'Jamendo Beats',
          artist: 'Electro',
          album: 'EP',
          durationMs: 210000,
          streamUri: 'https://jamendo.com/stream/555.mp3',
          playbackType: 'full'
        },
        {
          id: 'custom:unknown',
          // unknown / undefined provider
          title: 'Unknown Provider Track',
          artist: 'Unknown Artist',
          album: 'Unknown Album',
          durationMs: 120000,
          streamUri: 'https://unknown.com/stream.mp3',
          playbackType: 'full'
        }
      ];

      for (const track of nonJioTracks) {
        recoveryResolver.mockClear();
        genericTrackResolver.mockClear();

        await controller.playTrack(track);
        // Clear mocks before handleError to assert recovery invocation behavior
        recoveryResolver.mockClear();
        genericTrackResolver.mockClear();

        await (controller as any).handleError('Media stream error');

        expect(recoveryResolver).not.toHaveBeenCalled();
        expect(genericTrackResolver).not.toHaveBeenCalled();
        expect(controller.getState().status).toBe('error');
      }
    });

    it('Missing dedicated recovery resolver does not trigger generic fallback', async () => {
      const genericTrackResolver = vi.fn().mockResolvedValue({
        ...jioTrack,
        streamUri: 'https://example.com/generic-fallback.mp3'
      });

      controller.setTrackResolver(genericTrackResolver);
      // Deliberately no recoveryResolver configured
      controller.setRecoveryResolver(undefined);

      await controller.playTrack(jioTrack);
      // Slice 1.3: Fresh resolution occurs on initial play since incoming JioSaavn catalog stream is unverified
      expect(genericTrackResolver).toHaveBeenCalledTimes(1);
      genericTrackResolver.mockClear();

      await (controller as any).handleError('Audio format or stream URL is not supported by this browser');

      // Slice 1.2: Missing dedicated recovery resolver does NOT fall back to generic trackResolver
      expect(genericTrackResolver).not.toHaveBeenCalled();
      expect(controller.getState().status).toBe('error');
      expect(controller.getState().error).toBe('Audio format or stream URL is not supported by this browser');
    });

    it('A deliberate new playback attempt permits another recovery', async () => {
      const recoveryResolver = vi.fn().mockResolvedValue({
        ...jioTrack,
        streamUri: 'https://aac.saavncdn.com/fresh_320.mp4'
      });
      controller.setRecoveryResolver(recoveryResolver);

      await controller.playTrack(jioTrack);
      await (controller as any).handleError('Audio format or stream URL is not supported by this browser');
      expect(recoveryResolver).toHaveBeenCalledTimes(1);

      // Deliberate user action to replay track
      await controller.playTrack(jioTrack);
      // New error occurs: recovery is permitted again
      await (controller as any).handleError('Audio format or stream URL is not supported by this browser');
      expect(recoveryResolver).toHaveBeenCalledTimes(2);
    });

    it('Queue-end skipNext aborts active recovery and prevents stale track restoration', async () => {
      let capturedSignal: AbortSignal | undefined;
      let resolveRecovery: (t: Track) => void;
      const recoveryPromise = new Promise<Track>((res) => { resolveRecovery = res; });
      const recoveryResolver = vi.fn().mockImplementation((_track: Track, signal?: AbortSignal) => {
        capturedSignal = signal;
        return recoveryPromise;
      });
      controller.setRecoveryResolver(recoveryResolver);

      // 1. Play jioTrack as a single-track queue (no next track)
      await controller.playTrack(jioTrack, [jioTrack]);
      expect(controller.getState().currentTrack?.id).toBe(jioTrack.id);

      // 2. Error triggers recovery, resolver remains pending
      const errorPromise = (controller as any).handleError('Audio format error');
      expect(capturedSignal).toBeDefined();
      expect(capturedSignal?.aborted).toBe(false);

      // 3. User skips next when there is no next track in queue
      await controller.skipNext();

      // 4. Recovery AbortSignal must be aborted
      expect(capturedSignal?.aborted).toBe(true);

      // 5. Late recovery resolves in background
      resolveRecovery!({
        ...jioTrack,
        streamUri: 'https://aac.saavncdn.com/stale-queue-end-recovery.mp4'
      });
      await errorPromise;

      // 6. Player remains idle, paused, at position zero, with no stale track restoration
      const state = controller.getState();
      expect(state.status).toBe('idle');
      expect(state.isPlaying).toBe(false);
      expect(state.currentPositionMs).toBe(0);
      expect(state.currentTrack?.streamUri).not.toBe('https://aac.saavncdn.com/stale-queue-end-recovery.mp4');
      expect(mockAudio.paused).toBe(true);
    });

    it('Gapless handoff aborts previous track recovery and prevents stale overwrite', async () => {
      let capturedSignal: AbortSignal | undefined;
      let resolveRecovery: (t: Track) => void;
      const recoveryPromise = new Promise<Track>((res) => { resolveRecovery = res; });
      const recoveryResolver = vi.fn().mockImplementation((_track: Track, signal?: AbortSignal) => {
        capturedSignal = signal;
        return recoveryPromise;
      });
      controller.setRecoveryResolver(recoveryResolver);

      const nextTrack: Track = {
        ...sampleTracks[1],
        streamUri: 'https://cdn.example.com/stream-next.mp3'
      };

      // 1. Start JioSaavn track with nextTrack queued
      await controller.playTrack(jioTrack, [jioTrack, nextTrack]);
      expect(controller.getState().currentTrack?.id).toBe(jioTrack.id);

      // 2. Start recovery for JioSaavn track and keep resolver pending
      const errorPromise = (controller as any).handleError('Audio format error');
      expect(capturedSignal).toBeDefined();
      expect(capturedSignal?.aborted).toBe(false);

      // 3. Arrange for next track to be preloaded
      const audioEngine = (controller as any).audioEngine;
      vi.spyOn(audioEngine, 'hasPreloadedTrack').mockReturnValue(true);
      const handoffSpy = vi.spyOn(audioEngine, 'handoffToPreloaded').mockResolvedValue(true);

      // 4. Trigger handleEnded()
      await (controller as any).handleEnded();

      // 5. Verify handoffToPreloaded succeeded and recovery signal was aborted
      expect(handoffSpy).toHaveBeenCalledTimes(1);
      expect(capturedSignal?.aborted).toBe(true);
      expect(controller.getState().currentTrack?.id).toBe(nextTrack.id);
      expect(controller.getState().isPlaying).toBe(true);
      expect(controller.getState().status).toBe('playing');

      // 6. Resolve old recovery afterward
      resolveRecovery!({
        ...jioTrack,
        streamUri: 'https://aac.saavncdn.com/stale-recovered.mp4'
      });
      await errorPromise;

      // 7. Verify next track remains current and playing, no stale recovery overwrite
      expect(controller.getState().currentTrack?.id).toBe(nextTrack.id);
      expect(controller.getState().currentTrack?.streamUri).toBe('https://cdn.example.com/stream-next.mp3');
      expect(controller.getState().isPlaying).toBe(true);
      expect(controller.getState().status).toBe('playing');
    });

    it('Pending handoff interval aborts recovery before handoff promise resolves', async () => {
      let capturedSignal: AbortSignal | undefined;
      let resolveRecovery: (t: Track) => void;
      const recoveryPromise = new Promise<Track>((res) => { resolveRecovery = res; });
      const recoveryResolver = vi.fn().mockImplementation((_track: Track, signal?: AbortSignal) => {
        capturedSignal = signal;
        return recoveryPromise;
      });
      controller.setRecoveryResolver(recoveryResolver);

      const nextTrack: Track = {
        ...sampleTracks[1],
        streamUri: 'https://cdn.example.com/stream-next-pending.mp3'
      };

      // 1. Start JioSaavn track with nextTrack queued
      await controller.playTrack(jioTrack, [jioTrack, nextTrack]);
      expect(controller.getState().currentTrack?.id).toBe(jioTrack.id);

      // 2. Trigger recovery and keep resolver pending
      const errorPromise = (controller as any).handleError('Audio format error');
      expect(capturedSignal).toBeDefined();
      expect(capturedSignal?.aborted).toBe(false);

      // 3. Arrange next track as preloaded
      const audioEngine = (controller as any).audioEngine;
      vi.spyOn(audioEngine, 'hasPreloadedTrack').mockReturnValue(true);

      // 4. Mock handoffToPreloaded with a deferred promise
      let resolveHandoff: (val: boolean) => void;
      const handoffDeferred = new Promise<boolean>((res) => { resolveHandoff = res; });
      const handoffSpy = vi.spyOn(audioEngine, 'handoffToPreloaded').mockReturnValue(handoffDeferred);
      const loadAtPositionSpy = vi.spyOn(audioEngine, 'loadAtPosition');

      // 5. Trigger handleEnded() without awaiting its completion
      const handleEndedPromise = (controller as any).handleEnded();

      // 6. Verify old recovery signal is aborted while handoff promise is still pending
      expect(handoffSpy).toHaveBeenCalledTimes(1);
      expect(capturedSignal?.aborted).toBe(true);

      // 7. Resolve old recovery promise with stale stream URL while handoff is still pending
      resolveRecovery!({
        ...jioTrack,
        streamUri: 'https://aac.saavncdn.com/stale-pending-handoff.mp4'
      });
      await errorPromise;

      // 8. Verify old recovery cannot mutate current-track state or call loadAtPosition with stale URL
      expect(loadAtPositionSpy).not.toHaveBeenCalledWith('https://aac.saavncdn.com/stale-pending-handoff.mp4', expect.anything(), expect.anything());
      expect(controller.getState().currentTrack?.streamUri).not.toBe('https://aac.saavncdn.com/stale-pending-handoff.mp4');

      // 9. Resolve handoff promise successfully
      resolveHandoff!(true);
      await handleEndedPromise;

      // 10. Verify next track remains current and playing
      expect(controller.getState().currentTrack?.id).toBe(nextTrack.id);
      expect(controller.getState().currentTrack?.streamUri).toBe('https://cdn.example.com/stream-next-pending.mp3');
      expect(controller.getState().isPlaying).toBe(true);
      expect(controller.getState().status).toBe('playing');
    });

    it('Natural queue-end handleEnded aborts pending recovery and resets to idle', async () => {
      let capturedSignal: AbortSignal | undefined;
      let resolveRecovery: (t: Track) => void;
      const recoveryPromise = new Promise<Track>((res) => { resolveRecovery = res; });
      const recoveryResolver = vi.fn().mockImplementation((_track: Track, signal?: AbortSignal) => {
        capturedSignal = signal;
        return recoveryPromise;
      });
      controller.setRecoveryResolver(recoveryResolver);

      // 1. Play single track queue
      await controller.playTrack(jioTrack, [jioTrack]);

      // 2. Start recovery and keep resolver pending
      const errorPromise = (controller as any).handleError('Audio format error');
      expect(capturedSignal?.aborted).toBe(false);

      // 3. Track ends naturally with no next track in queue
      await (controller as any).handleEnded();

      // 4. Recovery must be aborted and state idle
      expect(capturedSignal?.aborted).toBe(true);

      resolveRecovery!({
        ...jioTrack,
        streamUri: 'https://aac.saavncdn.com/stale-natural-end.mp4'
      });
      await errorPromise;

      const state = controller.getState();
      expect(state.status).toBe('idle');
      expect(state.isPlaying).toBe(false);
      expect(state.currentPositionMs).toBe(0);
      expect(state.currentTrack?.streamUri).not.toBe('https://aac.saavncdn.com/stale-natural-end.mp4');
      expect(mockAudio.paused).toBe(true);
    });
  });

  describe('Session Storage Persistence & Restoration Sanitization (Slice 1.3A)', () => {
    let mockSessionStorage: {
      getItem: (key: string) => string | null;
      setItem: (key: string, value: string) => void;
      removeItem: (key: string) => void;
      clear: () => void;
      store: Record<string, string>;
    };

    beforeEach(() => {
      const store: Record<string, string> = {};
      mockSessionStorage = {
        getItem: vi.fn((key: string) => store[key] || null),
        setItem: vi.fn((key: string, val: string) => { store[key] = val; }),
        removeItem: vi.fn((key: string) => { delete store[key]; }),
        clear: vi.fn(() => { Object.keys(store).forEach(k => delete store[k]); }),
        store
      };

      vi.stubGlobal('sessionStorage', mockSessionStorage);
      vi.stubGlobal('window', {
        sessionStorage: mockSessionStorage
      });
    });

    afterEach(() => {
      vi.unstubAllGlobals();
    });

    it('persistSession() serializes session without streamUri in currentTrack, queue, or history', async () => {
      const trackWithStream: Track = {
        id: 'jiosaavn:active-session-1',
        title: 'Active Session Track',
        artist: 'Session Artist',
        album: 'Session Album',
        durationMs: 210000,
        provider: 'jiosaavn',
        providerTrackId: 'active-session-1',
        streamUri: 'https://aac.saavncdn.com/active-session.mp4',
        previewUrl: 'https://apple.com/preview.m4a'
      };

      const queuedTrackWithStream: Track = {
        id: 'jiosaavn:queued-session-2',
        title: 'Queued Session Track',
        artist: 'Queued Artist',
        album: 'Queued Album',
        durationMs: 180000,
        provider: 'jiosaavn',
        providerTrackId: 'queued-session-2',
        streamUri: 'https://aac.saavncdn.com/queued-session.mp4'
      };

      const sessionController = new PlaybackController([trackWithStream, queuedTrackWithStream], 0);

      // Force persistSession call
      (sessionController as any).persistSession();

      expect(mockSessionStorage.setItem).toHaveBeenCalledWith(
        'arclune_playback_session',
        expect.any(String)
      );

      const savedJson = mockSessionStorage.store['arclune_playback_session'];
      expect(savedJson).toBeDefined();

      const parsed = JSON.parse(savedJson);
      // currentTrack
      expect(parsed.currentTrack.id).toBe('jiosaavn:active-session-1');
      expect(parsed.currentTrack.streamUri).toBeUndefined();
      expect('streamUri' in parsed.currentTrack).toBe(false);
      expect(parsed.currentTrack.previewUrl).toBe('https://apple.com/preview.m4a');
      expect(parsed.currentTrack.title).toBe('Active Session Track');

      // queue
      expect(parsed.queue.length).toBe(1);
      expect(parsed.queue[0].id).toBe('jiosaavn:queued-session-2');
      expect(parsed.queue[0].streamUri).toBeUndefined();
      expect('streamUri' in parsed.queue[0]).toBe(false);

      // history
      expect(Array.isArray(parsed.history)).toBe(true);

      // position
      expect(typeof parsed.currentPositionMs).toBe('number');

      // Original objects must not be mutated
      expect(trackWithStream.streamUri).toBe('https://aac.saavncdn.com/active-session.mp4');
      expect(queuedTrackWithStream.streamUri).toBe('https://aac.saavncdn.com/queued-session.mp4');

      sessionController.destroy();
    });

    it('session restoration in constructor removes legacy streamUri from currentTrack, queue, and history', () => {
      // Pre-seed sessionStorage with a legacy session containing stale streamUri properties
      const legacySession = {
        currentTrack: {
          id: 'jiosaavn:restored-stale-1',
          title: 'Restored Song',
          artist: 'Artist Restored',
          album: 'Album Restored',
          durationMs: 250000,
          provider: 'jiosaavn',
          providerTrackId: 'restored-stale-1',
          streamUri: 'https://aac.saavncdn.com/stale-restore.mp4',
          previewUrl: 'https://apple.com/preview-restored.m4a'
        },
        queue: [
          {
            id: 'jiosaavn:restored-queue-2',
            title: 'Queued Stale Song',
            artist: 'Queue Artist',
            durationMs: 190000,
            provider: 'jiosaavn',
            providerTrackId: 'restored-queue-2',
            streamUri: 'https://aac.saavncdn.com/stale-queue.mp4'
          }
        ],
        history: [
          {
            id: 'jiosaavn:restored-hist-3',
            title: 'Hist Stale Song',
            artist: 'Hist Artist',
            durationMs: 180000,
            provider: 'jiosaavn',
            providerTrackId: 'restored-hist-3',
            streamUri: 'https://aac.saavncdn.com/stale-hist.mp4'
          }
        ],
        currentPositionMs: 54000
      };

      mockSessionStorage.store['arclune_playback_session'] = JSON.stringify(legacySession);

      // Construct controller without initial tracks to trigger session restoration
      const restoredController = new PlaybackController([], 0);

      const state = restoredController.getState();
      expect(state.currentTrack).toBeDefined();
      expect(state.currentTrack?.id).toBe('jiosaavn:restored-stale-1');
      expect(state.currentTrack?.streamUri).toBeUndefined();
      expect('streamUri' in (state.currentTrack as any)).toBe(false);
      expect(state.currentTrack?.previewUrl).toBe('https://apple.com/preview-restored.m4a');
      expect(state.currentTrack?.title).toBe('Restored Song');
      expect(state.currentPositionMs).toBe(54000);

      // Verify queue was also cleansed of streamUri
      const queue = restoredController.getQueue();
      expect(queue.length).toBe(1);
      expect(queue[0].id).toBe('jiosaavn:restored-queue-2');
      expect(queue[0].streamUri).toBeUndefined();
      expect('streamUri' in queue[0]).toBe(false);

      restoredController.destroy();
    });
  });
});
