/**
 * AudioEngine — Authoritative Dual-Deck HTML5 Audio & Web Audio API Manager
 *
 * Responsibilities:
 * - Owns Dual-Deck HTMLAudioElement instances (Active deck & Standby deck).
 * - Enables genuine gapless handoff: upcoming track is fully buffered on Standby deck,
 *   handing off immediately at track end without volume attenuation or decoder reset.
 * - Handles media lifecycle (load, play, pause, seek, volume, buffering).
 * - Manages Web Audio API AnalyserNode for real-time visualization without duplicate contexts.
 * - Handles CORS gracefully: falls back so audio playback is NEVER sacrificed for visualization.
 * - Cleans up listeners and audio nodes cleanly to prevent memory leaks.
 */

export interface AudioEngineCallbacks {
  onTimeUpdate: (positionMs: number) => void;
  onDurationChange: (durationMs: number) => void;
  onPlay: () => void;
  onPause: () => void;
  onBuffering: (isBuffering: boolean) => void;
  onEnded: () => void;
  onError: (errorMessage: string) => void;
}

export class AudioEngine {
  private activeAudio: HTMLAudioElement | null = null;
  private standbyAudio: HTMLAudioElement | null = null;
  private audioContext: AudioContext | null = null;
  private analyserNode: AnalyserNode | null = null;
  private sourceNode: MediaElementAudioSourceNode | null = null;
  private standbySourceNode: MediaElementAudioSourceNode | null = null;
  private callbacks: AudioEngineCallbacks | null = null;
  private isDestroyed = false;
  private currentSrc: string | null = null;
  private preloadedSrc: string | null = null;
  private crossOriginAttempted = true;

  // Backward compatibility getters for tests inspecting internal properties
  public get audio(): HTMLAudioElement | null {
    return this.activeAudio;
  }

  public get preloadAudio(): HTMLAudioElement | null {
    return this.standbyAudio;
  }

  constructor(callbacks?: AudioEngineCallbacks) {
    if (callbacks) {
      this.callbacks = callbacks;
    }
    this.initAudioElement();
  }

  public setCallbacks(callbacks: AudioEngineCallbacks): void {
    this.callbacks = callbacks;
  }

  private initAudioElement(): void {
    if (typeof Audio === 'undefined') return;

    this.activeAudio = new Audio();
    this.activeAudio.preload = 'auto';
    this.activeAudio.crossOrigin = 'anonymous';

    this.attachEventListeners(this.activeAudio);
  }

  private attachEventListeners(target: HTMLAudioElement | null): void {
    if (!target) return;

    target.addEventListener('timeupdate', this.handleTimeUpdate);
    target.addEventListener('durationchange', this.handleDurationChange);
    target.addEventListener('loadedmetadata', this.handleDurationChange);
    target.addEventListener('play', this.handlePlay);
    target.addEventListener('playing', this.handlePlaying);
    target.addEventListener('pause', this.handlePause);
    target.addEventListener('waiting', this.handleWaiting);
    target.addEventListener('canplay', this.handleCanPlay);
    target.addEventListener('ended', this.handleEnded);
    target.addEventListener('error', this.handleError);
  }

  private detachEventListeners(target: HTMLAudioElement | null): void {
    if (!target) return;

    target.removeEventListener('timeupdate', this.handleTimeUpdate);
    target.removeEventListener('durationchange', this.handleDurationChange);
    target.removeEventListener('loadedmetadata', this.handleDurationChange);
    target.removeEventListener('play', this.handlePlay);
    target.removeEventListener('playing', this.handlePlaying);
    target.removeEventListener('pause', this.handlePause);
    target.removeEventListener('waiting', this.handleWaiting);
    target.removeEventListener('canplay', this.handleCanPlay);
    target.removeEventListener('ended', this.handleEnded);
    target.removeEventListener('error', this.handleError);
  }

  private handleTimeUpdate = (): void => {
    if (!this.activeAudio || this.isDestroyed) return;
    const positionMs = Math.floor(this.activeAudio.currentTime * 1000);
    this.callbacks?.onTimeUpdate(positionMs);
  };

  private handleDurationChange = (): void => {
    if (!this.activeAudio || this.isDestroyed) return;
    const duration = this.activeAudio.duration;
    if (isFinite(duration) && duration > 0) {
      this.callbacks?.onDurationChange(Math.floor(duration * 1000));
    }
  };

  private handlePlay = (): void => {
    if (this.isDestroyed) return;
    this.ensureAudioContextActive();
  };

  private handlePlaying = (): void => {
    if (this.isDestroyed) return;
    this.callbacks?.onBuffering(false);
    this.callbacks?.onPlay();
  };

  private handlePause = (): void => {
    if (this.isDestroyed) return;
    this.callbacks?.onPause();
  };

  private handleWaiting = (): void => {
    if (this.isDestroyed) return;
    this.callbacks?.onBuffering(true);
  };

  private handleCanPlay = (): void => {
    if (this.isDestroyed) return;
    this.callbacks?.onBuffering(false);
  };

  private handleEnded = (): void => {
    if (this.isDestroyed) return;
    this.callbacks?.onEnded();
  };

  private handleError = (): void => {
    if (!this.activeAudio || this.isDestroyed) return;

    const error = this.activeAudio.error;
    let message = 'Audio playback error';

    if (error) {
      const code = error.code;
      if (code === 1 /* MEDIA_ERR_ABORTED */) {
        message = 'Playback was aborted by the user or browser';
      } else if (code === 2 /* MEDIA_ERR_NETWORK */) {
        message = 'Network error caused media download to fail';
      } else if (code === 3 /* MEDIA_ERR_DECODE */) {
        message = 'Audio playback failed due to decoding corruption';
      } else if (code === 4 /* MEDIA_ERR_SRC_NOT_SUPPORTED */) {
        // If crossOrigin was set and the stream failed due to missing CORS headers,
        // attempt recovery by reloading without crossOrigin (playback works, visualizer degrades)
        if (this.crossOriginAttempted && this.currentSrc) {
          console.warn('[AudioEngine] Stream failed with crossOrigin=anonymous; retrying with plain streaming fallback.');
          this.crossOriginAttempted = false;
          this.activeAudio.crossOrigin = null;
          this.activeAudio.src = this.currentSrc;
          this.activeAudio.load();
          this.activeAudio.play().catch(e => console.warn('[AudioEngine] Fallback play error:', e.message));
          return;
        }
        message = 'Audio format or stream URL is not supported by this browser';
      } else {
        message = error.message || 'Unknown media error';
      }
    }

    this.callbacks?.onBuffering(false);
    this.callbacks?.onError(message);
  };

  /**
   * Initializes or resumes the Web Audio API AnalyserNode.
   */
  public ensureAudioContextActive(): void {
    try {
      const AudioCtx = (typeof window !== 'undefined' && (window.AudioContext || (window as any).webkitAudioContext)) ||
        (typeof globalThis !== 'undefined' && (globalThis as any).AudioContext);
      if (!AudioCtx) return;

      const ctx = this.audioContext || new AudioCtx();
      this.audioContext = ctx;

      if (ctx.state === 'suspended') {
        ctx.resume().catch(() => {});
      }

      if (!this.analyserNode) {
        const analyser = ctx.createAnalyser();
        analyser.fftSize = 64; // Yields 32 frequency bins, ideal for spectrum display
        analyser.smoothingTimeConstant = 0.8;
        analyser.connect(ctx.destination);
        this.analyserNode = analyser;
      }

      if (this.activeAudio && this.analyserNode && !this.sourceNode) {
        try {
          const source = ctx.createMediaElementSource(this.activeAudio);
          source.connect(this.analyserNode);
          this.sourceNode = source;
        } catch (_nodeErr) {
          // Non-fatal if already connected or CORS blocked
        }
      }

      if (this.standbyAudio && this.analyserNode && !this.standbySourceNode) {
        try {
          const standbySource = ctx.createMediaElementSource(this.standbyAudio);
          standbySource.connect(this.analyserNode);
          this.standbySourceNode = standbySource;
        } catch (_nodeErr) {
          // Non-fatal
        }
      }
    } catch (err: any) {
      console.warn('[AudioEngine] Web Audio initialization warning:', err.message);
    }
  }

  /**
   * Reads raw frequency data into target Uint8Array (0-255).
   */
  public getFrequencyData(targetArray: Uint8Array): void {
    if (this.analyserNode) {
      try {
        (this.analyserNode as any).getByteFrequencyData(targetArray);
        return;
      } catch (_e) {
        // Fallback below
      }
    }
    // If analyser unavailable, fill with zeroes
    targetArray.fill(0);
  }

  /**
   * Loads a stream URI and optionally begins playback immediately on active deck.
   */
  public async load(src: string, autoPlay: boolean = true): Promise<void> {
    if (!this.activeAudio) return;

    this.currentSrc = src;
    this.crossOriginAttempted = true;
    this.activeAudio.crossOrigin = 'anonymous';
    this.activeAudio.src = src;
    this.activeAudio.load();

    if (autoPlay) {
      await this.play();
    }
  }

  /**
   * Begins or resumes playback on active deck.
   */
  public async play(): Promise<void> {
    if (!this.activeAudio) return;
    this.ensureAudioContextActive();

    try {
      await this.activeAudio.play();
    } catch (err: any) {
      if (err.name === 'NotAllowedError') {
        this.callbacks?.onError('Playback prevented by browser autoplay policy. Click play to listen.');
      } else if (err.name === 'AbortError') {
        // Ignored: rapid skip caused previous play to abort
      } else {
        this.callbacks?.onError(err.message || 'Failed to start playback');
      }
      throw err;
    }
  }

  /**
   * Pauses current playback.
   */
  public pause(): void {
    if (!this.activeAudio) return;
    this.activeAudio.pause();
  }

  /**
   * Seeks to position in milliseconds.
   */
  public seek(positionMs: number): void {
    if (!this.activeAudio) return;
    const seconds = Math.max(0, positionMs / 1000);
    this.activeAudio.currentTime = seconds;
  }

  /**
   * Sets volume between 0.0 and 1.0.
   */
  public setVolume(volume: number): void {
    const clamped = Math.max(0, Math.min(1, volume));
    if (this.activeAudio) {
      this.activeAudio.volume = clamped;
    }
    if (this.standbyAudio) {
      this.standbyAudio.volume = clamped;
    }
  }

  /**
   * Sets mute state.
   */
  public setMuted(muted: boolean): void {
    if (this.activeAudio) {
      this.activeAudio.muted = muted;
    }
    if (this.standbyAudio) {
      this.standbyAudio.muted = muted;
    }
  }

  /**
   * Smoothly transitions volume to targetVolume over durationMs.
   */
  public fadeVolume(targetVolume: number, durationMs: number): Promise<void> {
    if (!this.activeAudio || durationMs <= 0) {
      if (this.activeAudio) {
        this.setVolume(targetVolume);
      }
      return Promise.resolve();
    }
    const clampedTarget = Math.max(0, Math.min(1, targetVolume));
    const startVolume = this.activeAudio.volume;
    const diff = clampedTarget - startVolume;
    if (Math.abs(diff) < 0.01) {
      this.setVolume(clampedTarget);
      return Promise.resolve();
    }
    const startTime = typeof performance !== 'undefined' ? performance.now() : Date.now();
    return new Promise((resolve) => {
      const step = () => {
        if (!this.activeAudio || this.isDestroyed) {
          resolve();
          return;
        }
        const now = typeof performance !== 'undefined' ? performance.now() : Date.now();
        const elapsed = now - startTime;
        const progress = Math.min(1, elapsed / durationMs);
        this.setVolume(startVolume + diff * progress);
        if (progress < 1) {
          if (typeof requestAnimationFrame !== 'undefined') {
            requestAnimationFrame(step);
          } else {
            setTimeout(step, 16);
          }
        } else {
          this.setVolume(clampedTarget);
          resolve();
        }
      };
      if (typeof requestAnimationFrame !== 'undefined') {
        requestAnimationFrame(step);
      } else {
        setTimeout(step, 16);
      }
    });
  }

  /**
   * Preloads upcoming audio resource into the Standby Deck to eliminate transition gaps.
   */
  public preloadTrack(src: string): void {
    if (typeof Audio === 'undefined' || !src || this.isDestroyed) return;
    try {
      if (!this.standbyAudio) {
        this.standbyAudio = new Audio();
        this.standbyAudio.crossOrigin = 'anonymous';
        this.standbyAudio.preload = 'auto';
      }
      if (this.preloadedSrc !== src) {
        this.preloadedSrc = src;
        this.standbyAudio.src = src;
        this.standbyAudio.load();
      }
    } catch (_e) {
      // Non-fatal preload failure
    }
  }

  /**
   * Checks if standby deck has preloaded the specified stream URI.
   */
  public hasPreloadedTrack(src: string): boolean {
    if (!this.standbyAudio || !this.preloadedSrc || !src) return false;
    return this.preloadedSrc === src;
  }

  /**
   * Clears the standby deck (e.g. on user track switch or queue invalidation).
   */
  public clearPreload(): void {
    if (this.standbyAudio) {
      this.standbyAudio.pause();
      this.standbyAudio.src = '';
      this.preloadedSrc = null;
    }
  }

  /**
   * Executes genuine gapless handoff: triggers immediate playback on the preloaded Standby Deck,
   * stops previous Active Deck cleanly (0ms overlap), and swaps deck pointers.
   */
  public async handoffToPreloaded(): Promise<boolean> {
    if (!this.standbyAudio || !this.preloadedSrc || this.isDestroyed) {
      return false;
    }

    try {
      const incoming = this.standbyAudio;
      const outgoing = this.activeAudio;

      if (outgoing) {
        incoming.volume = outgoing.volume;
        incoming.muted = outgoing.muted;
      }

      // 1. Start incoming audio first so playback begins instantaneously
      await incoming.play();

      // 2. Immediately stop outgoing audio cleanly (0ms overlap)
      if (outgoing) {
        this.detachEventListeners(outgoing);
        outgoing.pause();
        outgoing.currentTime = 0;
        outgoing.src = '';
      }

      // 3. Swap deck pointers
      this.activeAudio = incoming;
      this.standbyAudio = outgoing || new Audio();
      this.currentSrc = this.preloadedSrc;
      this.preloadedSrc = null;

      // 4. Attach event listeners to new active deck and activate Web Audio
      this.attachEventListeners(this.activeAudio);
      this.ensureAudioContextActive();

      return true;
    } catch (err: any) {
      console.warn('[AudioEngine] Dual-deck seamless handoff failed:', err.message);
      return false;
    }
  }

  /**
   * Gets current playback position in milliseconds.
   */
  public getCurrentPositionMs(): number {
    return this.activeAudio ? Math.floor(this.activeAudio.currentTime * 1000) : 0;
  }

  /**
   * Gets audio duration in milliseconds.
   */
  public getDurationMs(): number {
    if (!this.activeAudio || !isFinite(this.activeAudio.duration)) return 0;
    return Math.floor(this.activeAudio.duration * 1000);
  }

  /**
   * Checks if audio is currently playing.
   */
  public isPlaying(): boolean {
    return !!this.activeAudio && !this.activeAudio.paused && !this.activeAudio.ended && this.activeAudio.readyState > 2;
  }

  /**
   * Cleans up audio resources, detached events, and closes audio context.
   */
  public destroy(): void {
    this.isDestroyed = true;
    this.detachEventListeners(this.activeAudio);

    if (this.activeAudio) {
      this.activeAudio.pause();
      this.activeAudio.src = '';
      this.activeAudio.load();
      this.activeAudio = null;
    }

    if (this.standbyAudio) {
      this.detachEventListeners(this.standbyAudio);
      this.standbyAudio.pause();
      this.standbyAudio.src = '';
      this.standbyAudio.load();
      this.standbyAudio = null;
    }

    if (this.sourceNode) {
      try {
        this.sourceNode.disconnect();
      } catch (_e) {}
      this.sourceNode = null;
    }

    if (this.standbySourceNode) {
      try {
        this.standbySourceNode.disconnect();
      } catch (_e) {}
      this.standbySourceNode = null;
    }

    if (this.analyserNode) {
      try {
        this.analyserNode.disconnect();
      } catch (_e) {}
      this.analyserNode = null;
    }

    if (this.audioContext && this.audioContext.state !== 'closed') {
      try {
        this.audioContext.close().catch(() => {});
      } catch (_e) {}
      this.audioContext = null;
    }
  }
}
