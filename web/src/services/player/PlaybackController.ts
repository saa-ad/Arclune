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
import {
  sanitizeTrackForStorage,
  sanitizeTracksForStorage
} from '../storage/TrackStorageSanitizer';
import { PersistentTrack } from '../storage/StorageTypes';
import { StreamCache } from './StreamCache';
import {
  evaluateProviderFreshness,
  isResolverIdentityValid,
  mergeResolvedTrackStream
} from './ProviderFreshnessPolicy';

const SESSION_STORAGE_KEY = 'arclune_playback_session';

interface PersistedPlaybackSession {
  currentTrack: PersistentTrack;
  queue: PersistentTrack[];
  history: PersistentTrack[];
  currentPositionMs: number;
}

export class PlaybackController {
  private audioEngine: AudioEngine;
  private queueManager: QueueManager;
  private state: PlaybackState;
  private lastKnownPositionMs: number = 0;
  private previousVolume: number = 0.8;
  private currentRequestId: number = 0;
  private streamOperationCounter: number = 0;
  private activePreloadOpId: number = 0;
  private activePreloadTrackId: string | null = null;
  private trackResolver?: (track: Track) => Promise<Track | null>;
  private recoveryResolver?: (track: Track, signal?: AbortSignal) => Promise<Track | null>;
  private userWantsPlayback: boolean = false;
  private retriedTracks: Set<string> = new Set();
  private activeRecoveryOpId: number = 0;
  private activeRecoveryAbortController: AbortController | null = null;
  private activeRecoveryPromise: Promise<boolean> | null = null;
  private activeRecoveryTrackId: string | null = null;
  private activeRecoveryRequestId: number | null = null;

  private stateListeners: Set<PlaybackStateListener> = new Set();
  private progressListeners: Set<ProgressListener> = new Set();
  private queueListeners: Set<QueueListener> = new Set();
  private playbackStartedListeners: Set<(track: Track) => void> = new Set();
  private lastRecordedPlayId: string | null = null;
  private crossfadeDurationMs: number = 0;
  private hasPreloadedNext: boolean = false;
  private streamCache: StreamCache = new StreamCache();
  private lastPersistedPositionMs: number = 0;

  // Backward-compatibility accessor
  public get preResolvedTracks(): Map<string, Track> {
    const map = new Map<string, Track>();
    if (this.state?.currentTrack) {
      const cached = this.streamCache.get(this.state.currentTrack.id);
      if (cached) map.set(this.state.currentTrack.id, cached);
    }
    for (const t of this.queueManager?.getQueue() || []) {
      const cached = this.streamCache.get(t.id);
      if (cached) map.set(t.id, cached);
    }
    return map;
  }

  public getStreamCache(): StreamCache {
    return this.streamCache;
  }

  constructor(
    initialTracks: Track[] = [],
    startIndex: number = 0,
    trackResolver?: (track: Track) => Promise<Track | null>,
    recoveryResolver?: (track: Track, signal?: AbortSignal) => Promise<Track | null>
  ) {
    this.trackResolver = trackResolver;
    this.recoveryResolver = recoveryResolver;
    this.queueManager = new QueueManager(initialTracks, startIndex);
    let initialTrack = this.queueManager.getCurrentTrack();
    let initialPositionMs = 0;

    // Respect restored state on reload if no explicit initialTracks provided
    if (!initialTrack && initialTracks.length === 0 && typeof window !== 'undefined' && window.sessionStorage) {
      try {
        const raw = window.sessionStorage.getItem(SESSION_STORAGE_KEY);
        if (raw) {
          const session: PersistedPlaybackSession = JSON.parse(raw);
          if (session.currentTrack && session.currentTrack.id) {
            initialTrack = sanitizeTrackForStorage(session.currentTrack);
            initialPositionMs = session.currentPositionMs || 0;
            const sanitizedQueue = sanitizeTracksForStorage(session.queue || []);
            const fullQueue = [initialTrack, ...sanitizedQueue];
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
          currentTrack: sanitizeTrackForStorage(this.state.currentTrack),
          queue: sanitizeTracksForStorage(this.queueManager.getQueue()),
          history: sanitizeTracksForStorage(this.queueManager.getHistory()),
          currentPositionMs: this.state.currentPositionMs
        };
        window.sessionStorage.setItem(SESSION_STORAGE_KEY, JSON.stringify(session));
      } else {
        window.sessionStorage.removeItem(SESSION_STORAGE_KEY);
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
    const cached = this.streamCache.get(nextTrack.id);
    const freshness = evaluateProviderFreshness(nextTrack);

    let streamUrl: string | undefined;
    if (cached && cached.streamUri) {
      streamUrl = cached.streamUri;
    } else if (freshness.category === 'stable_direct' && nextTrack.streamUri) {
      streamUrl = nextTrack.streamUri;
    } else if (freshness.category === 'preview_only') {
      streamUrl = nextTrack.previewUrl;
    }

    if (streamUrl) {
      this.hasPreloadedNext = true;
      this.audioEngine.preloadTrack(streamUrl);
    } else if (this.trackResolver) {
      const targetNextId = nextTrack.id;
      const targetPreloadOpId = ++this.streamOperationCounter;
      this.activePreloadOpId = targetPreloadOpId;
      this.activePreloadTrackId = targetNextId;

      this.trackResolver(nextTrack).then(resolved => {
        // Prevent stale background preload resolutions from overwriting a newer standby preload
        // after queue changes, track switches, or newer preload requests.
        if (this.activePreloadOpId !== targetPreloadOpId) return;
        const currentUpcoming = this.queueManager.getQueue();
        if (currentUpcoming.length === 0 || currentUpcoming[0]?.id !== targetNextId) return;

        if (resolved && isResolverIdentityValid(nextTrack, resolved)) {
          const merged = mergeResolvedTrackStream(nextTrack, resolved);

          if (merged.streamUri && merged.playbackType !== 'preview') {
            this.streamCache.set(merged, targetPreloadOpId);
          }

          const resolvedUrl = merged.streamUri || merged.previewUrl;
          if (resolvedUrl && this.activePreloadOpId === targetPreloadOpId) {
            this.hasPreloadedNext = true;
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
      this.userWantsPlayback = true;
      this.notifyQueue();

      // Phase 10F Genuine Dual-Deck Gapless Handoff:
      const preResolved = this.streamCache.get(nextTrack.id) || nextTrack;
      const streamUrl = preResolved.streamUri || preResolved.previewUrl;

      if (streamUrl && this.audioEngine.hasPreloadedTrack(streamUrl)) {
        this.abortActiveRecovery();
        this.currentRequestId++;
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

      await this.loadAndPlay(nextTrack, 0);
    } else {
      this.abortActiveRecovery();
      this.currentRequestId++;
      this.userWantsPlayback = false;
      this.audioEngine.pause();
      this.audioEngine.seek(0);
      this.state.isPlaying = false;
      this.state.status = 'idle';
      this.state.currentPositionMs = 0;
      this.notifyState();
      this.notifyProgress(0, this.state.durationMs);
      this.persistSession();
    }
  };

  private abortActiveRecovery(): void {
    if (this.activeRecoveryAbortController) {
      this.activeRecoveryAbortController.abort();
      this.activeRecoveryAbortController = null;
    }
  }

  private isRecoveryEligible(track: Track | null, errorMessage: string): boolean {
    if (!track) return false;

    // Filter out client-side / user-directed errors that are not CDN/network failures
    const lower = (errorMessage || '').toLowerCase();
    if (
      lower.includes('autoplay') ||
      lower.includes('notallowederror') ||
      lower.includes('aborted by the user') ||
      lower.includes('decoding corruption')
    ) {
      return false;
    }

    // Must have a dedicated recovery resolver configured
    if (!this.recoveryResolver) {
      return false;
    }

    // Require explicit JioSaavn identity
    const provider = (track.provider || '').toLowerCase();
    const isJioSaavn = provider === 'jiosaavn' || track.id.startsWith('jiosaavn:');
    if (!isJioSaavn) {
      return false;
    }

    return true;
  }

  private async attemptStreamRecovery(
    errorReason: string,
    positionMs: number
  ): Promise<boolean> {
    const currentTrack = this.state.currentTrack;
    if (!this.isRecoveryEligible(currentTrack, errorReason)) {
      return false;
    }
    const track = currentTrack!;

    // If recovery is already in flight for this exact track and request generation, join existing operation
    if (
      this.activeRecoveryPromise &&
      this.activeRecoveryTrackId === track.id &&
      this.activeRecoveryRequestId === this.currentRequestId
    ) {
      console.warn(`[PlaybackController] Recovery already in flight for "${track.title}"; joining existing recovery operation`);
      return this.activeRecoveryPromise;
    }

    // Single recovery attempt per playback action
    if (this.retriedTracks.has(track.id)) {
      return false;
    }

    if (!this.recoveryResolver) {
      return false;
    }

    this.retriedTracks.add(track.id);

    // Abort any previous recovery operation
    this.abortActiveRecovery();

    const opId = ++this.activeRecoveryOpId;
    const abortController = new AbortController();
    this.activeRecoveryAbortController = abortController;
    const requestId = this.currentRequestId;
    this.activeRecoveryTrackId = track.id;
    this.activeRecoveryRequestId = requestId;

    const resumePos = positionMs;
    console.warn(`[PlaybackController] Attempting stream recovery for "${track.title}" at ${resumePos}ms (op=${opId}, req=${requestId})`);

    this.state.isLoading = true;
    this.state.isBuffering = true;
    this.state.error = null;
    this.notifyState();

    const recoveryPromise = (async (): Promise<boolean> => {
      let refreshed: Track | null = null;
      try {
        refreshed = await this.recoveryResolver!(track, abortController.signal);
      } catch (recoveryErr: any) {
        if (recoveryErr.name === 'AbortError' || abortController.signal.aborted) {
          return false;
        }
        console.warn('[PlaybackController] Stream recovery failed:', recoveryErr.message);
      }

      // Verify generation and operation identity before proceeding
      if (
        this.activeRecoveryOpId !== opId ||
        this.currentRequestId !== requestId ||
        abortController.signal.aborted
      ) {
        return false;
      }

      if (!refreshed?.streamUri || typeof refreshed.streamUri !== 'string') {
        console.warn(`[PlaybackController] No valid refreshed stream URL returned for "${track.title}"`);
        return false;
      }

      // Preserve original track identity and metadata
      const updatedTrack: Track = {
        ...track,
        ...refreshed,
        id: track.id,
        title: track.title,
        artist: track.artist,
        album: track.album,
        provider: track.provider || 'jiosaavn',
        streamUri: refreshed.streamUri,
        playbackType: 'full'
      };

      this.state.currentTrack = updatedTrack;
      this.queueManager.updateCurrentTrack(updatedTrack);
      this.streamCache.set(updatedTrack, ++this.streamOperationCounter);
      this.notifyQueue();
      this.notifyState();
      this.persistSession();

      // Respect user playback intent (if user paused during recovery, load paused)
      const playAfterLoad = this.userWantsPlayback && this.currentRequestId === requestId;

      try {
        await this.audioEngine.loadAtPosition(refreshed.streamUri, resumePos, playAfterLoad);
      } catch (loadErr: any) {
        if (
          this.activeRecoveryOpId !== opId ||
          this.currentRequestId !== requestId ||
          abortController.signal.aborted
        ) {
          return false;
        }
        console.warn('[PlaybackController] Failed to load refreshed stream at position:', loadErr.message);
        return false;
      }

      if (
        this.activeRecoveryOpId !== opId ||
        this.currentRequestId !== requestId ||
        abortController.signal.aborted
      ) {
        return false;
      }

      this.state.isLoading = false;
      this.state.isBuffering = false;
      this.state.error = null;
      if (playAfterLoad) {
        this.state.isPlaying = true;
        this.state.status = 'playing';
      } else {
        this.state.isPlaying = false;
        this.state.status = 'paused';
      }
      this.notifyState();
      return true;
    })().finally(() => {
      // Clean up ONLY if this operation is still the active one
      if (this.activeRecoveryOpId === opId) {
        this.activeRecoveryAbortController = null;
        this.activeRecoveryPromise = null;
        this.activeRecoveryTrackId = null;
        this.activeRecoveryRequestId = null;
      }
    });

    this.activeRecoveryPromise = recoveryPromise;
    return recoveryPromise;
  }

  private handleError = async (errorMessage: string): Promise<void> => {
    console.error('[PlaybackController] Audio Engine Error:', errorMessage);

    const currentTrack = this.state.currentTrack;
    const currentPos = this.state.currentPositionMs;
    const requestId = this.currentRequestId;

    // Invalidate the failed track from cache so next play attempt resolves fresh
    if (currentTrack?.id) {
      this.streamCache.delete(currentTrack.id, ++this.streamOperationCounter);
    }

    const recovered = await this.attemptStreamRecovery(errorMessage, currentPos);
    if (!recovered) {
      if (this.currentRequestId === requestId && this.state.currentTrack?.id === currentTrack?.id) {
        this.state.error = errorMessage;
        this.state.status = 'error';
        this.state.isPlaying = false;
        this.state.isLoading = false;
        this.state.isBuffering = false;
        this.notifyState();
      }
    }
  };

  // ── Public Controls ───────────────────────────────────────────────────

  public setTrackResolver(resolver: (track: Track) => Promise<Track | null>): void {
    this.trackResolver = resolver;
  }

  public setRecoveryResolver(resolver?: (track: Track, signal?: AbortSignal) => Promise<Track | null>): void {
    this.recoveryResolver = resolver;
  }

  /**
   * Plays a specific track immediately. If contextTracks is provided,
   * configures the upcoming queue based on context.
   * New track selection always begins at position 0.
   */
  public async playTrack(track: Track, contextTracks?: Track[]): Promise<void> {
    this.userWantsPlayback = true;
    this.state.error = null;
    this.queueManager.playTrack(track, contextTracks);
    this.notifyQueue();
    await this.loadAndPlay(track, 0);
  }

  private async loadAndPlay(track: Track, initialPositionMs: number = 0): Promise<void> {
    this.abortActiveRecovery();
    this.retriedTracks.delete(track.id);
    this.lastRecordedPlayId = null;
    this.hasPreloadedNext = false;

    // 1. Check fresh stream cache
    const cached = this.streamCache.get(track.id);
    let activeTrack = cached || track;
    const freshness = evaluateProviderFreshness(activeTrack);

    // If dynamic provider and not in fresh streamCache, do not trust an incoming catalog streamUri
    let streamUrl: string | undefined;
    if (cached && cached.streamUri) {
      streamUrl = cached.streamUri;
    } else if (freshness.category === 'refresh_required') {
      // Dynamic stream: incoming catalog streamUri is ephemeral/unverified; must resolve fresh
      streamUrl = undefined;
    } else if (freshness.category === 'stable_direct') {
      streamUrl = activeTrack.streamUri;
    } else if (freshness.category === 'preview_only') {
      streamUrl = activeTrack.previewUrl || activeTrack.streamUri;
    }

    // Fallback: If no resolver is available at all (e.g. offline/mock tests), allow incoming streamUri
    if (!streamUrl && !this.trackResolver && activeTrack.streamUri) {
      streamUrl = activeTrack.streamUri;
    }

    const requestId = ++this.currentRequestId;
    const streamOpId = ++this.streamOperationCounter;

    this.state.currentTrack = activeTrack;
    this.state.playbackType = activeTrack.playbackType || (activeTrack.previewUrl ? 'preview' : 'full');
    this.state.durationMs = activeTrack.durationMs;
    this.state.currentPositionMs = initialPositionMs;
    this.state.isLoading = true;
    this.state.status = 'loading';
    this.state.error = null;
    this.notifyState();
    this.notifyProgress(initialPositionMs, activeTrack.durationMs);
    this.persistSession();

    // Trigger pre-resolution & buffering for the next upcoming track N+1
    this.preloadUpcomingTrack();

    // Dynamic resolution if streamUrl is missing or unverified
    if (!streamUrl && this.trackResolver) {
      try {
        const resolved = await this.trackResolver(activeTrack);
        if (this.currentRequestId !== requestId) return;
        if (resolved) {
          if (isResolverIdentityValid(activeTrack, resolved)) {
            activeTrack = mergeResolvedTrackStream(activeTrack, resolved);
            streamUrl = activeTrack.streamUri || activeTrack.previewUrl;
            if (activeTrack.streamUri && activeTrack.playbackType !== 'preview') {
              this.streamCache.set(activeTrack, streamOpId);
            }
            this.state.currentTrack = activeTrack;
            this.state.playbackType = activeTrack.playbackType || 'full';
            this.state.durationMs = activeTrack.durationMs;
            this.notifyState();
            this.persistSession();
          } else {
            console.warn(`[PlaybackController] Rejected mismatched stream resolver result for track "${track.title}"`);
          }
        }
      } catch (err: any) {
        console.warn('[PlaybackController] Dynamic track stream resolution failed:', err.message);
      }
    }

    // Fallback to previewUrl if full stream resolution unavailable
    if (!streamUrl && activeTrack.previewUrl) {
      streamUrl = activeTrack.previewUrl;
      activeTrack.playbackType = 'preview';
      this.state.playbackType = 'preview';
      this.notifyState();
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
      this.audioEngine.setVolume(this.state.isMuted ? 0 : this.state.volume);

      const shouldAutoPlay = this.userWantsPlayback;
      if (initialPositionMs > 0) {
        await this.audioEngine.loadAtPosition(streamUrl, initialPositionMs, shouldAutoPlay);
      } else {
        await this.audioEngine.load(streamUrl, shouldAutoPlay);
      }

      if (this.currentRequestId !== requestId) {
        // Discard stale load if user changed track while audio was loading
        return;
      }

      if (!shouldAutoPlay) {
        this.state.isPlaying = false;
        this.state.status = 'paused';
        this.state.isLoading = false;
        this.notifyState();
      }
    } catch (err: any) {
      if (this.currentRequestId !== requestId) return;
      console.warn('[PlaybackController] Failed to load stream, attempting stream recovery:', err.message);

      const recovered = await this.attemptStreamRecovery(err.message, initialPositionMs);
      if (!recovered) {
        if (this.currentRequestId !== requestId) return;
        this.state.error = `Playback failed for "${activeTrack.title}"`;
        this.state.status = 'error';
        this.state.isLoading = false;
        this.state.isPlaying = false;
        this.notifyState();
      }
    }
  }

  /**
   * Resumes or starts playback.
   */
  public async play(): Promise<void> {
    this.userWantsPlayback = true;
    if (!this.state.currentTrack) {
      const next = this.queueManager.getNextTrack();
      if (next) {
        this.notifyQueue();
        await this.loadAndPlay(next, 0);
      }
      return;
    }

    if (this.state.error || this.state.status === 'idle') {
      if (this.state.currentTrack) {
        this.retriedTracks.delete(this.state.currentTrack.id);
      }
      // Preserve restored position when resuming from idle
      const resumePos = this.state.currentPositionMs || 0;
      await this.loadAndPlay(this.state.currentTrack, resumePos);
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
    this.userWantsPlayback = false;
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
      this.userWantsPlayback = true;
      await this.loadAndPlay(next, 0);
    } else {
      this.abortActiveRecovery();
      this.currentRequestId++;
      this.userWantsPlayback = false;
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
      this.userWantsPlayback = true;
      await this.loadAndPlay(prev, 0);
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
    const removed = this.queueManager.removeFromQueue(index);
    if (removed?.id) {
      this.streamCache.delete(removed.id, ++this.streamOperationCounter);
      if (this.activePreloadTrackId === removed.id) {
        this.activePreloadOpId = ++this.streamOperationCounter;
        this.audioEngine.clearPreload();
      }
    }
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
    this.activePreloadOpId = ++this.streamOperationCounter;
    this.audioEngine.clearPreload();
    this.hasPreloadedNext = false;
    this.preloadUpcomingTrack();
    this.persistSession();
  }

  /**
   * Clears upcoming queue.
   */
  public clearQueue(): void {
    const currentTrack = this.state.currentTrack;
    const currentCached = currentTrack?.id ? this.streamCache.get(currentTrack.id) : null;

    this.activePreloadOpId = ++this.streamOperationCounter;
    this.audioEngine.clearPreload();
    this.hasPreloadedNext = false;

    this.queueManager.clearQueue();
    const clearOpId = ++this.streamOperationCounter;
    this.streamCache.clear(clearOpId);

    // Preserve active playing track in cache
    if (currentTrack && currentCached?.streamUri) {
      this.streamCache.set(currentCached, ++this.streamOperationCounter);
    }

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
    this.userWantsPlayback = false;
    this.currentRequestId++;
    this.abortActiveRecovery();
    this.activePreloadOpId = ++this.streamOperationCounter;
    this.streamCache.clear(++this.streamOperationCounter);
    this.activeRecoveryOpId++;
    this.activeRecoveryPromise = null;
    this.activeRecoveryTrackId = null;
    this.activeRecoveryRequestId = null;
    this.state.isPlaying = false;
    if (this.state.status === 'playing') {
      this.state.status = 'idle';
    }
    if (typeof document !== 'undefined') {
      document.removeEventListener('visibilitychange', this.handleVisibilityChange);
    }
    this.audioEngine.destroy();
    this.stateListeners.clear();
    this.progressListeners.clear();
    this.queueListeners.clear();
  }
}
