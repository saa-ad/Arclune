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
});
