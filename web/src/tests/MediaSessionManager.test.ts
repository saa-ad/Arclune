import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { MediaSessionManager } from '../services/system/MediaSessionManager';
import { PlaybackController } from '../services/player/PlaybackController';
import { Track } from '../types';

describe('MediaSessionManager', () => {
  let controller: PlaybackController;
  let manager: MediaSessionManager;
  let mockMediaSession: any;

  const testTrack: Track = {
    id: 'test:song-1',
    title: 'Clocks',
    artist: 'Coldplay',
    album: 'A Rush of Blood to the Head',
    durationMs: 307000,
    artworkUrl: 'https://example.com/clocks.jpg'
  };

  beforeEach(() => {
    vi.restoreAllMocks();

    mockMediaSession = {
      metadata: null,
      playbackState: 'none',
      setActionHandler: vi.fn(),
      setPositionState: vi.fn()
    };

    // Attach mock mediaSession to global navigator
    if (typeof navigator !== 'undefined') {
      Object.defineProperty(navigator, 'mediaSession', {
        value: mockMediaSession,
        configurable: true,
        writable: true
      });
    }

    (globalThis as any).MediaMetadata = class {
      title: string;
      artist: string;
      album: string;
      artwork: any[];
      constructor(init: any) {
        this.title = init.title;
        this.artist = init.artist;
        this.album = init.album;
        this.artwork = init.artwork;
      }
    };

    controller = new PlaybackController([testTrack], 0);
  });

  afterEach(() => {
    manager?.destroy();
    controller?.destroy();
  });

  it('registers supported media session action handlers on initialization', () => {
    manager = new MediaSessionManager(controller);

    expect(mockMediaSession.setActionHandler).toHaveBeenCalledWith('play', expect.any(Function));
    expect(mockMediaSession.setActionHandler).toHaveBeenCalledWith('pause', expect.any(Function));
    expect(mockMediaSession.setActionHandler).toHaveBeenCalledWith('previoustrack', expect.any(Function));
    expect(mockMediaSession.setActionHandler).toHaveBeenCalledWith('nexttrack', expect.any(Function));
    expect(mockMediaSession.setActionHandler).toHaveBeenCalledWith('seekbackward', expect.any(Function));
    expect(mockMediaSession.setActionHandler).toHaveBeenCalledWith('seekforward', expect.any(Function));
    expect(mockMediaSession.setActionHandler).toHaveBeenCalledWith('seekto', expect.any(Function));
    expect(mockMediaSession.setActionHandler).toHaveBeenCalledWith('stop', expect.any(Function));
  });

  it('synchronizes track metadata when track changes', () => {
    manager = new MediaSessionManager(controller);

    // Initial state trigger
    expect(mockMediaSession.metadata).not.toBeNull();
    expect(mockMediaSession.metadata.title).toBe('Clocks');
    expect(mockMediaSession.metadata.artist).toBe('Coldplay');
    expect(mockMediaSession.metadata.album).toBe('A Rush of Blood to the Head');
    expect(mockMediaSession.metadata.artwork).toHaveLength(6); // multiple resolution sizes
    expect(mockMediaSession.metadata.artwork[0].sizes).toBe('96x96');
  });

  it('updates playbackState when play/pause occurs', () => {
    manager = new MediaSessionManager(controller);

    // Simulate play action from controller
    vi.spyOn(controller, 'getState').mockReturnValue({
      ...controller.getState(),
      isPlaying: true,
      status: 'playing'
    });

    // Notify listeners
    (controller as any).notifyState();
    expect(mockMediaSession.playbackState).toBe('playing');

    // Simulate pause action
    vi.spyOn(controller, 'getState').mockReturnValue({
      ...controller.getState(),
      isPlaying: false,
      status: 'paused'
    });
    (controller as any).notifyState();
    expect(mockMediaSession.playbackState).toBe('paused');
  });

  it('synchronizes position state with setPositionState', () => {
    manager = new MediaSessionManager(controller);

    (controller as any).notifyProgress(45000, 307000);

    expect(mockMediaSession.setPositionState).toHaveBeenCalledWith({
      duration: 307,
      playbackRate: 1.0,
      position: 45
    });
  });

  it('dispatches seek to controller on seekto action', () => {
    const seekSpy = vi.spyOn(controller, 'seek').mockImplementation(() => {});
    manager = new MediaSessionManager(controller);

    // Find seekto handler
    const calls = mockMediaSession.setActionHandler.mock.calls;
    const seekToCall = calls.find((c: any) => c[0] === 'seekto');
    expect(seekToCall).toBeDefined();

    const seekToHandler = seekToCall[1];
    seekToHandler({ action: 'seekto', seekTime: 65 });

    expect(seekSpy).toHaveBeenCalledWith(65000);
  });

  it('cleans up handlers and clears metadata on destroy', () => {
    manager = new MediaSessionManager(controller);
    manager.destroy();

    expect(mockMediaSession.metadata).toBeNull();
    expect(mockMediaSession.playbackState).toBe('none');
    expect(mockMediaSession.setActionHandler).toHaveBeenCalledWith('play', null);
    expect(mockMediaSession.setActionHandler).toHaveBeenCalledWith('pause', null);
  });

  it('handles environment gracefully when mediaSession is not supported', () => {
    if (typeof navigator !== 'undefined') {
      Object.defineProperty(navigator, 'mediaSession', {
        value: undefined,
        configurable: true,
        writable: true
      });
    }

    expect(() => {
      const unsupportedManager = new MediaSessionManager(controller);
      unsupportedManager.destroy();
    }).not.toThrow();
  });
});
