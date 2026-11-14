import { PlaybackController } from '../player/PlaybackController';
import { PlaybackState, ProgressState } from '../player/PlaybackTypes';
import { Track } from '../../types';

export class MediaSessionManager {
  private controller: PlaybackController;
  private unsubscribeState: (() => void) | null = null;
  private unsubscribeProgress: (() => void) | null = null;
  private isDestroyed = false;
  private lastTrackId: string | null = null;

  constructor(controller: PlaybackController) {
    this.controller = controller;
    this.init();
  }

  private isSupported(): boolean {
    return (
      typeof navigator !== 'undefined' &&
      !!navigator &&
      !!navigator.mediaSession
    );
  }

  private init(): void {
    if (!this.isSupported()) return;

    this.registerActionHandlers();

    // Subscribe to state changes (track change, play/pause, buffering)
    this.unsubscribeState = this.controller.subscribe((state: PlaybackState) => {
      this.handleStateChange(state);
    });

    // Subscribe to progress changes (scrubbing, timeupdate)
    this.unsubscribeProgress = this.controller.subscribeProgress((progress: ProgressState) => {
      this.handleProgressChange(progress);
    });
  }

  /**
   * Register standard hardware and OS media action handlers
   */
  private registerActionHandlers(): void {
    if (!this.isSupported() || !navigator.mediaSession) return;

    const actionMap: Array<[MediaSessionAction, (details: MediaSessionActionDetails) => void]> = [
      ['play', () => this.controller.play()],
      ['pause', () => this.controller.pause()],
      ['previoustrack', () => this.controller.skipPrevious()],
      ['nexttrack', () => this.controller.skipNext()],
      ['seekbackward', (details) => {
        const offset = (details.seekOffset || 10) * 1000;
        const cur = this.controller.getState().currentPositionMs;
        this.controller.seek(Math.max(0, cur - offset));
      }],
      ['seekforward', (details) => {
        const offset = (details.seekOffset || 10) * 1000;
        const cur = this.controller.getState().currentPositionMs;
        const dur = this.controller.getState().durationMs;
        this.controller.seek(Math.min(dur, cur + offset));
      }],
      ['seekto', (details) => {
        if (typeof details.seekTime === 'number' && !isNaN(details.seekTime)) {
          this.controller.seek(Math.max(0, details.seekTime * 1000));
        }
      }],
      ['stop', () => this.controller.pause()]
    ];

    actionMap.forEach(([action, handler]) => {
      try {
        navigator.mediaSession.setActionHandler(action, handler);
      } catch (_e) {
        // Some browsers may not support specific actions (e.g., seekbackward)
      }
    });
  }

  private handleStateChange(state: PlaybackState): void {
    if (!this.isSupported() || this.isDestroyed || !navigator.mediaSession) return;

    // 1. Sync playback state (playing, paused, none)
    try {
      if (state.isPlaying) {
        navigator.mediaSession.playbackState = 'playing';
      } else if (state.status === 'paused') {
        navigator.mediaSession.playbackState = 'paused';
      } else {
        navigator.mediaSession.playbackState = 'none';
      }
    } catch (_e) {}

    // 2. Sync metadata on track change
    const currentTrack = state.currentTrack;
    if (currentTrack) {
      if (currentTrack.id !== this.lastTrackId) {
        this.lastTrackId = currentTrack.id;
        this.updateMetadata(currentTrack);
      }
    } else {
      this.lastTrackId = null;
      this.clearMetadata();
    }
  }

  private updateMetadata(track: Track): void {
    if (!this.isSupported() || typeof MediaMetadata === 'undefined' || !navigator.mediaSession) return;

    try {
      const artworkList: MediaImage[] = [];
      if (track.artworkUrl) {
        // Provide multiple standard dimensions for lockscreens, notifications, and CarPlay/Auto
        [96, 128, 192, 256, 384, 512].forEach((size) => {
          artworkList.push({
            src: track.artworkUrl!,
            sizes: `${size}x${size}`,
            type: 'image/jpeg'
          });
        });
      }

      navigator.mediaSession.metadata = new MediaMetadata({
        title: track.title,
        artist: track.artist,
        album: track.album || 'Arclune Catalog',
        artwork: artworkList
      });
    } catch (err) {
      console.warn('[MediaSessionManager] Failed to set media metadata:', err);
    }
  }

  private handleProgressChange(progress: ProgressState): void {
    if (!this.isSupported() || this.isDestroyed || !navigator.mediaSession) return;

    if (typeof navigator.mediaSession.setPositionState === 'function') {
      try {
        const durationSec = progress.durationMs > 0 ? progress.durationMs / 1000 : 0;
        const positionSec = progress.currentPositionMs > 0 ? progress.currentPositionMs / 1000 : 0;

        if (durationSec > 0 && isFinite(durationSec) && isFinite(positionSec)) {
          navigator.mediaSession.setPositionState({
            duration: Math.max(0, durationSec),
            playbackRate: 1.0,
            position: Math.max(0, Math.min(positionSec, durationSec))
          });
        }
      } catch (_e) {
        // Ignored for browsers throwing on boundary conditions
      }
    }
  }

  public clearMetadata(): void {
    if (!this.isSupported() || !navigator.mediaSession) return;
    try {
      navigator.mediaSession.metadata = null;
      navigator.mediaSession.playbackState = 'none';
    } catch (_e) {}
  }

  public destroy(): void {
    this.isDestroyed = true;
    if (this.unsubscribeState) {
      this.unsubscribeState();
      this.unsubscribeState = null;
    }
    if (this.unsubscribeProgress) {
      this.unsubscribeProgress();
      this.unsubscribeProgress = null;
    }

    if (this.isSupported() && navigator.mediaSession) {
      const actions: MediaSessionAction[] = [
        'play',
        'pause',
        'previoustrack',
        'nexttrack',
        'seekbackward',
        'seekforward',
        'seekto',
        'stop'
      ];
      actions.forEach((action) => {
        try {
          navigator.mediaSession.setActionHandler(action, null);
        } catch (_e) {}
      });
      this.clearMetadata();
    }
  }
}
