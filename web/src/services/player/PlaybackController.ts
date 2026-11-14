import { Track, RepeatMode } from '../../types';
import { AudioEngine } from './AudioEngine';
import { QueueManager } from './QueueManager';
import {
  PlaybackState,
  ProgressState,
  PlaybackStateListener,
  ProgressListener,
  QueueListener
} from './PlaybackTypes';

const SESSION_STORAGE_KEY = 'arclune_playback_session';

interface PersistedPlaybackSession {
  currentTrack: Track;
  queue: Track[];
  history: Track[];
  currentPositionMs: number;
}

export class PlaybackController {
  private audioEngine: AudioEngine;
  private queueManager: QueueManager;
  private state: PlaybackState;
  private lastKnownPositionMs: number = 0;
  private previousVolume: number = 0.8;
  private currentRequestId: number = 0;
  private trackResolver?: (track: Track) => Promise<Track | null>;

  private stateListeners: Set<PlaybackStateListener> = new Set();
  private progressListeners: Set<ProgressListener> = new Set();
  private queueListeners: Set<QueueListener> = new Set();
  private playbackStartedListeners: Set<(track: Track) => void> = new Set();
  private lastRecordedPlayId: string | null = null;
  private crossfadeDurationMs: number = 0;
  private hasPreloadedNext: boolean = false;
  private preResolvedTracks: Map<string, Track> = new Map();
  private lastPersistedPositionMs: number = 0;

  constructor(
    initialTracks: Track[] = [],
    startIndex: number = 0,
    trackResolver?: (track: Track) => Promise<Track | null>
  ) {
    this.trackResolver = trackResolver;
    this.queueManager = new QueueManager(initialTracks, startIndex);
    let initialTrack = this.queueManager.getCurrentTrack();
    let initialPositionMs = 0;

    // Respect restored state on reload if no explicit initialTracks provided
    if (!initialTrack && initialTracks.length === 0 && typeof window !== 'undefined' && window.sessionStorage) {
      try {
        const raw = sessionStorage.getItem(SESSION_STORAGE_KEY);
        if (raw) {
          const session: PersistedPlaybackSession = JSON.parse(raw);
          if (session.currentTrack && session.currentTrack.id) {
            initialTrack = session.currentTrack;
            initialPositionMs = session.currentPositionMs || 0;
            const fullQueue = [initialTrack, ...(session.queue || [])];
            this.queueManager = new QueueManager(fullQueue, 0);
          }
        }
      } catch (_e) {
        // Fallback to fresh launch state
      }
    }

    this.state = {
      currentTrack: initialTrack,
      status: 'idle',
      isPlaying: false,
      isBuffering: false,
      isLoading: false,
      currentPositionMs: initialPositionMs,
      durationMs: initialTrack ? initialTrack.durationMs : 0,
      volume: 0.8,
      isMuted: false,
      shuffle: false,
      repeatMode: 'off',
      error: null,
      playbackType: initialTrack?.playbackType || 'full'
    };

    this.audioEngine = new AudioEngine({
      onTimeUpdate: this.handleTimeUpdate,
      onDurationChange: this.handleDurationChange,
      onPlay: this.handlePlay,
      onPause: this.handlePause,
      onBuffering: this.handleBuffering,
      onEnded: this.handleEnded,
      onError: this.handleError
    });

    if (typeof document !== 'undefined') {
      document.addEventListener('visibilitychange', this.handleVisibilityChange);
    }
  }

  private handleVisibilityChange = (): void => {
    if (typeof document !== 'undefined' && document.visibilityState === 'visible') {
      this.audioEngine.ensureAudioContextActive();
      const currentPos = this.audioEngine.getCurrentPositionMs();
      const duration = this.audioEngine.getDurationMs();
      if (currentPos >= 0) {
        this.state.currentPositionMs = currentPos;
        if (duration > 0) this.state.durationMs = duration;
        this.notifyProgress(this.state.currentPositionMs, this.state.durationMs);
        this.notifyState();
      }
    }
  };

  // ── State Subscriptions ───────────────────────────────────────────────

  public subscribe(listener: PlaybackStateListener): () => void {
    this.stateListeners.add(listener);
    listener(this.getState());
    return () => this.stateListeners.delete(listener);
  }

  public subscribeProgress(listener: ProgressListener): () => void {
    this.progressListeners.add(listener);
    const effectiveDuration = this.state.durationMs || this.state.currentTrack?.durationMs || 1000;
    listener({
      currentPositionMs: this.lastKnownPositionMs,
      durationMs: effectiveDuration,
      progressRatio: Math.min(1, this.lastKnownPositionMs / effectiveDuration)
    });
    return () => this.progressListeners.delete(listener);
  }

  public subscribeQueue(listener: QueueListener): () => void {
    this.queueListeners.add(listener);
    listener(this.queueManager.getQueue(), this.queueManager.getHistory());
    return () => this.queueListeners.delete(listener);
  }

  public subscribePlaybackStarted(listener: (track: Track) => void): () => void {
    this.playbackStartedListeners.add(listener);
    return () => this.playbackStartedListeners.delete(listener);
  }

  public getState(): PlaybackState {
    return { ...this.state };
  }

  public getQueue(): Track[] {
    return this.queueManager.getQueue();
  }

  public getHistory(): Track[] {
    return this.queueManager.getHistory();
  }

  private notifyState(): void {
    const currentState = this.getState();
    this.stateListeners.forEach(listener => {
      try {
        listener(currentState);
      } catch (err) {
        console.error('[PlaybackController] Error in state listener:', err);
      }
    });
  }

  private notifyProgress(positionMs: number, durationMs: number): void {
    this.lastKnownPositionMs = positionMs;
    const effectiveDuration = durationMs > 0 ? durationMs : (this.state.currentTrack?.durationMs || 1000);
    const progress: ProgressState = {
      currentPositionMs: positionMs,
      durationMs: effectiveDuration,
      progressRatio: Math.min(1, Math.max(0, positionMs / effectiveDuration))
    };

    this.progressListeners.forEach(listener => {
      try {
        listener(progress);
      } catch (err) {
        console.error('[PlaybackController] Error in progress listener:', err);
      }
    });
  }

  private notifyQueue(): void {
    const q = this.queueManager.getQueue();
    const h = this.queueManager.getHistory();
    this.queueListeners.forEach(listener => {
      try {
        listener(q, h);
      } catch (err) {
        console.error('[PlaybackController] Error in queue listener:', err);
      }
    });
  }

  // ── Audio Engine Event Handlers ───────────────────────────────────────

  private persistSession(): void {
    if (typeof window === 'undefined' || !window.sessionStorage) return;
    try {
      if (this.state.currentTrack) {
        const session: PersistedPlaybackSession = {
          currentTrack: this.state.currentTrack,
          queue: this.queueManager.getQueue(),
          history: this.queueManager.getHistory(),
          currentPositionMs: this.state.currentPositionMs
        };
        sessionStorage.setItem(SESSION_STORAGE_KEY, JSON.stringify(session));
      } else {
        sessionStorage.removeItem(SESSION_STORAGE_KEY);
      }
    } catch (_e) {
      // Non-fatal quota/security exception
    }
  }

  /**
   * Ahead-of-time preloads and pre-resolves upcoming track N+1 to achieve genuine gapless playback.
   */
  private preloadUpcomingTrack(): void {
    const upcoming = this.queueManager.getQueue();
    if (upcoming.length === 0) return;
    const nextTrack = upcoming[0];
    const cached = this.preResolvedTracks.get(nextTrack.id);
    const streamUrl = cached?.streamUri || nextTrack.streamUri || nextTrack.previewUrl;

    if (streamUrl) {
      this.audioEngine.preloadTrack(streamUrl);
    } else if (this.trackResolver) {
      this.trackResolver(nextTrack).then(resolved => {
        if (resolved && (resolved.streamUri || resolved.previewUrl)) {
          const merged = { ...nextTrack, ...resolved };
          this.preResolvedTracks.set(nextTrack.id, merged);
          const resolvedUrl = merged.streamUri || merged.previewUrl;
          if (resolvedUrl) {
            this.audioEngine.preloadTrack(resolvedUrl);
          }
        }
      }).catch(err => {
        console.warn('[PlaybackController] Background preload resolution warning:', err);
      });
    }
  }

  private handleTimeUpdate = (positionMs: number): void => {
    this.state.currentPositionMs = positionMs;
    this.notifyProgress(positionMs, this.state.durationMs);

    // Throttled session update (approx every 5s)
    if (Math.abs(positionMs - this.lastPersistedPositionMs) > 5000) {
      this.lastPersistedPositionMs = positionMs;
      this.persistSession();
    }

    const remainingMs = this.state.durationMs - positionMs;

    // Genuine Gapless Preload: Pre-buffer upcoming track N+1 when within 10000ms of end
    if (this.state.durationMs > 5000 && remainingMs <= 10000 && !this.hasPreloadedNext) {
      this.hasPreloadedNext = true;
      this.preloadUpcomingTrack();
    }
  };

  private handleDurationChange = (durationMs: number): void => {
    if (durationMs > 0) {
      this.state.durationMs = durationMs;
      this.notifyState();
      this.notifyProgress(this.state.currentPositionMs, durationMs);
    }
  };

  private handlePlay = (): void => {
    this.state.isPlaying = true;
    this.state.status = 'playing';
    this.state.isLoading = false;
    this.notifyState();

    if (this.state.currentTrack && this.state.currentTrack.id) {
      if (this.lastRecordedPlayId !== this.state.currentTrack.id) {
        this.lastRecordedPlayId = this.state.currentTrack.id;
        for (const listener of this.playbackStartedListeners) {
          try {
            listener(this.state.currentTrack);
          } catch (err) {
            console.warn('[PlaybackController] Error in playbackStartedListener:', err);
          }
        }
      }
    }
  };

  private handlePause = (): void => {
    this.state.isPlaying = false;
    if (this.state.status === 'playing') {
      this.state.status = 'paused';
    }
    this.notifyState();
  };

  private handleBuffering = (isBuffering: boolean): void => {
    this.state.isBuffering = isBuffering;
    if (isBuffering && this.state.isPlaying) {
      this.state.status = 'buffering';
    } else if (!isBuffering && this.state.isPlaying) {
      this.state.status = 'playing';
    }
    this.notifyState();
  };

  private handleEnded = async (): Promise<void> => {
    this.state.status = 'ended';
    const { nextTrack, shouldLoopCurrent } = this.queueManager.onTrackEnded();

    if (shouldLoopCurrent && nextTrack) {
      this.audioEngine.seek(0);
      try {
        await this.audioEngine.play();
      } catch (_e) {}
      return;
    }

    if (nextTrack) {
      this.notifyQueue();

      // Phase 10F Genuine Dual-Deck Gapless Handoff:
      const preResolved = this.preResolvedTracks.get(nextTrack.id) || nextTrack;
      const streamUrl = preResolved.streamUri || preResolved.previewUrl;

      if (streamUrl && this.audioEngine.hasPreloadedTrack(streamUrl)) {
        const handedOff = await this.audioEngine.handoffToPreloaded();
        if (handedOff) {
          this.state.currentTrack = preResolved;
          this.state.playbackType = preResolved.playbackType || (preResolved.previewUrl ? 'preview' : 'full');
          this.state.durationMs = preResolved.durationMs;
          this.state.currentPositionMs = 0;
          this.state.isLoading = false;
          this.state.isPlaying = true;
          this.state.status = 'playing';
          this.state.error = null;
          this.notifyState();
          this.notifyProgress(0, preResolved.durationMs);
          this.persistSession();
          this.hasPreloadedNext = false;

          // Immediately preload upcoming track N+1 of the new queue state
          this.preloadUpcomingTrack();
          return;
        }
      }

      await this.loadAndPlay(nextTrack);
    } else {
      this.state.isPlaying = false;
      this.state.status = 'idle';
      this.state.currentPositionMs = 0;
      this.notifyState();
      this.notifyProgress(0, this.state.durationMs);
      this.persistSession();
    }
  };

  private retriedTracks: Set<string> = new Set();
  private isRecoveringStream: boolean = false;

  private handleError = async (errorMessage: string): Promise<void> => {
    console.error('[PlaybackController] Audio Engine Error:', errorMessage);

    const currentTrack = this.state.currentTrack;
    if (
      currentTrack &&
      this.trackResolver &&
      !this.retriedTracks.has(currentTrack.id) &&
      !this.isRecoveringStream
    ) {
      this.retriedTracks.add(currentTrack.id);
      this.isRecoveringStream = true;
      const resumePos = this.state.currentPositionMs;
      console.warn(`[PlaybackController] Attempting stream recovery for "${currentTrack.title}" at ${resumePos}ms`);

      this.state.isLoading = true;
      this.state.isBuffering = true;
      this.state.error = null;
      this.notifyState();

      try {
        const refreshed = await this.trackResolver(currentTrack);
        if (refreshed?.streamUri && refreshed.streamUri !== currentTrack.streamUri) {
          const updatedTrack = { ...currentTrack, ...refreshed };
          this.state.currentTrack = updatedTrack;
          await this.audioEngine.load(refreshed.streamUri, true);
          if (resumePos > 1000) {
            this.audioEngine.seek(resumePos);
          }
          this.isRecoveringStream = false;
          return;
        }
      } catch (recoveryErr: any) {
        console.warn('[PlaybackController] Stream recovery failed:', recoveryErr.message);
      } finally {
        this.isRecoveringStream = false;
      }
    }

    this.state.error = errorMessage;
    this.state.status = 'error';
    this.state.isPlaying = false;
    this.state.isLoading = false;
    this.state.isBuffering = false;
    this.notifyState();
  };

  // ── Public Controls ───────────────────────────────────────────────────

  public setTrackResolver(resolver: (track: Track) => Promise<Track | null>): void {
    this.trackResolver = resolver;
  }

  /**
   * Plays a specific track immediately. If contextTracks is provided,
   * configures the upcoming queue based on context.
   */
  public async playTrack(track: Track, contextTracks?: Track[]): Promise<void> {
    this.state.error = null;
    this.queueManager.playTrack(track, contextTracks);
    this.notifyQueue();
    await this.loadAndPlay(track);
  }

  private async loadAndPlay(track: Track): Promise<void> {
    this.retriedTracks.delete(track.id);
    this.lastRecordedPlayId = null;
    this.hasPreloadedNext = false;

    // Use pre-resolved track metadata/stream if available
    let activeTrack = this.preResolvedTracks.get(track.id) || track;
    let streamUrl = activeTrack.streamUri || activeTrack.previewUrl;
    const requestId = ++this.currentRequestId;

    this.state.currentTrack = activeTrack;
    this.state.playbackType = activeTrack.playbackType || (activeTrack.previewUrl ? 'preview' : 'full');
    this.state.durationMs = activeTrack.durationMs;
    this.state.currentPositionMs = 0;
    this.state.isLoading = true;
    this.state.status = 'loading';
    this.state.error = null;
    this.notifyState();
    this.notifyProgress(0, activeTrack.durationMs);
    this.persistSession();

    // Trigger pre-resolution & buffering for the next upcoming track N+1
    this.preloadUpcomingTrack();

    // Dynamic resolution if streamUrl is missing
    if (!streamUrl && this.trackResolver) {
      try {
        const resolved = await this.trackResolver(activeTrack);
        if (this.currentRequestId !== requestId) return;
        if (resolved?.streamUri || resolved?.previewUrl) {
          activeTrack = { ...activeTrack, ...resolved };
          streamUrl = activeTrack.streamUri || activeTrack.previewUrl;
          this.state.currentTrack = activeTrack;
          this.state.playbackType = activeTrack.playbackType || 'full';
          this.state.durationMs = activeTrack.durationMs;
          this.preResolvedTracks.set(activeTrack.id, activeTrack);
          this.notifyState();
          this.persistSession();
        }
      } catch (err: any) {
        console.warn('[PlaybackController] Dynamic track stream resolution failed:', err.message);
      }
    }

    if (!streamUrl) {
      if (this.currentRequestId !== requestId) return;
      this.state.error = `No audio stream available for "${activeTrack.title}"`;
      this.state.status = 'error';
      this.state.isLoading = false;
      this.state.isPlaying = false;
      this.notifyState();
      return;
    }

    try {
      // Genuine gapless, non-overlapping transition: maintain steady volume
      this.audioEngine.setVolume(this.state.isMuted ? 0 : this.state.volume);
      await this.audioEngine.load(streamUrl, true);
      if (this.currentRequestId !== requestId) {
        // Discard stale load if user changed track while audio was loading
        return;
      }
    } catch (err: any) {
      if (this.currentRequestId !== requestId) return;
      console.warn('[PlaybackController] Failed to load stream, attempting single refresh:', err.message);

      // Attempt single refresh resolution if track has a resolver
      if (this.trackResolver) {
        try {
          const refreshed = await this.trackResolver(activeTrack);
          if (this.currentRequestId !== requestId) return;
          if (refreshed?.streamUri && refreshed.streamUri !== streamUrl) {
            activeTrack = { ...activeTrack, ...refreshed };
            this.state.currentTrack = activeTrack;
            this.preResolvedTracks.set(activeTrack.id, activeTrack);
            this.persistSession();
            await this.audioEngine.load(refreshed.streamUri, true);
            return;
          }
        } catch (_refreshErr) {}
      }

      this.state.error = `Playback failed for "${activeTrack.title}"`;
      this.state.status = 'error';
      this.state.isLoading = false;
      this.state.isPlaying = false;
      this.notifyState();
    }
  }

  /**
   * Resumes or starts playback.
   */
  public async play(): Promise<void> {
    if (!this.state.currentTrack) {
      const next = this.queueManager.getNextTrack();
      if (next) {
        this.notifyQueue();
        await this.loadAndPlay(next);
      }
      return;
    }

    if (this.state.error || this.state.status === 'idle') {
      await this.loadAndPlay(this.state.currentTrack);
      return;
    }

    try {
      await this.audioEngine.play();
    } catch (_e) {}
  }

  /**
   * Pauses playback.
   */
  public pause(): void {
    this.audioEngine.pause();
  }

  /**
   * Toggles play/pause.
   */
  public async togglePlay(): Promise<void> {
    if (this.state.isPlaying) {
      this.pause();
    } else {
      await this.play();
    }
  }

  /**
   * Advances to next track in queue.
   */
  public async skipNext(): Promise<void> {
    const next = this.queueManager.getNextTrack();
    this.notifyQueue();
    if (next) {
      await this.loadAndPlay(next);
    } else {
      this.audioEngine.pause();
      this.audioEngine.seek(0);
      this.state.isPlaying = false;
      this.state.status = 'idle';
      this.state.currentPositionMs = 0;
      this.notifyState();
      this.notifyProgress(0, this.state.durationMs);
    }
  }

  /**
   * Rewinds to start of track if > 3 seconds, or advances to previous track in history.
   */
  public async skipPrevious(): Promise<void> {
    if (this.state.currentPositionMs > 3000) {
      this.seek(0);
      return;
    }

    const prev = this.queueManager.getPreviousTrack();
    this.notifyQueue();
    if (prev) {
      await this.loadAndPlay(prev);
    } else {
      this.seek(0);
    }
  }

  /**
   * Seeks to position in milliseconds.
   */
  public seek(positionMs: number): void {
    this.audioEngine.seek(positionMs);
    this.state.currentPositionMs = positionMs;
    this.notifyProgress(positionMs, this.state.durationMs);
  }

  /**
   * Sets volume between 0.0 and 1.0.
   */
  public setVolume(volume: number): void {
    const clamped = Math.max(0, Math.min(1, volume));
    this.state.volume = clamped;
    this.state.isMuted = clamped === 0;
    this.audioEngine.setVolume(clamped);
    this.audioEngine.setMuted(this.state.isMuted);
    this.notifyState();
  }

  /**
   * Sets crossfade transition duration in milliseconds (0 to disable).
   */
  public setCrossfadeDuration(durationMs: number): void {
    this.crossfadeDurationMs = Math.max(0, durationMs);
  }

  /**
   * Gets current crossfade transition duration in milliseconds.
   */
  public getCrossfadeDuration(): number {
    return this.crossfadeDurationMs;
  }

  /**
   * Toggles mute on/off.
   */
  public toggleMute(): void {
    if (this.state.isMuted) {
      const restoredVol = this.previousVolume > 0 ? this.previousVolume : 0.8;
      this.state.isMuted = false;
      this.state.volume = restoredVol;
      this.audioEngine.setVolume(restoredVol);
      this.audioEngine.setMuted(false);
    } else {
      this.previousVolume = this.state.volume;
      this.state.isMuted = true;
      this.audioEngine.setMuted(true);
    }
    this.notifyState();
  }

  /**
   * Toggles shuffle on/off.
   */
  public toggleShuffle(): void {
    const newShuffle = !this.state.shuffle;
    this.state.shuffle = newShuffle;
    this.queueManager.setShuffle(newShuffle);
    this.notifyState();
    this.notifyQueue();
  }

  /**
   * Cycles repeat mode: off -> all -> one -> off.
   */
  public cycleRepeatMode(): void {
    const cycleMap: Record<RepeatMode, RepeatMode> = {
      off: 'all',
      all: 'one',
      one: 'off'
    };
    const newMode = cycleMap[this.state.repeatMode];
    this.state.repeatMode = newMode;
    this.queueManager.setRepeatMode(newMode);
    this.notifyState();
  }

  /**
   * Appends track to upcoming queue.
   */
  public addToQueue(track: Track): void {
    this.queueManager.addToQueue(track);
    this.notifyQueue();
    this.preloadUpcomingTrack();
    this.persistSession();
  }

  /**
   * Inserts track next in queue.
   */
  public playNext(track: Track): void {
    this.queueManager.playNext(track);
    this.notifyQueue();
    this.hasPreloadedNext = false;
    this.preloadUpcomingTrack();
    this.persistSession();
  }

  /**
   * Removes track at index from upcoming queue.
   */
  public removeFromQueue(index: number): void {
    this.queueManager.removeFromQueue(index);
    this.notifyQueue();
    this.hasPreloadedNext = false;
    this.preloadUpcomingTrack();
    this.persistSession();
  }

  /**
   * Reorders tracks in queue.
   */
  public reorderQueue(fromIndex: number, toIndex: number): void {
    this.queueManager.reorderQueue(fromIndex, toIndex);
    this.notifyQueue();
    this.hasPreloadedNext = false;
    this.preloadUpcomingTrack();
    this.persistSession();
  }

  /**
   * Clears upcoming queue.
   */
  public clearQueue(): void {
    this.queueManager.clearQueue();
    this.preResolvedTracks.clear();
    this.notifyQueue();
    this.persistSession();
  }

  /**
   * Fills buffer with raw real-time frequency data from the AnalyserNode.
   */
  public getFrequencyData(targetArray: Uint8Array): void {
    this.audioEngine.getFrequencyData(targetArray);
  }

  /**
   * Synchronizes like/favorite status across the currently loaded track.
   */
  public updateTrackLikeStatus(trackId: string, isLiked: boolean): void {
    let changed = false;
    if (this.state.currentTrack && this.state.currentTrack.id === trackId) {
      this.state.currentTrack = { ...this.state.currentTrack, isLiked };
      changed = true;
    }
    if (changed) {
      this.notifyState();
    }
  }

  /**
   * Cleans up audio engine, visibility listeners, and observer subscriptions.
   */
  public destroy(): void {
    if (typeof document !== 'undefined') {
      document.removeEventListener('visibilitychange', this.handleVisibilityChange);
    }
    this.audioEngine.destroy();
    this.stateListeners.clear();
    this.progressListeners.clear();
    this.queueListeners.clear();
  }
}
