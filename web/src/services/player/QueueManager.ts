import { Track, RepeatMode } from '../../types';

export class QueueManager {
  private currentTrack: Track | null = null;
  private queue: Track[] = [];              // Upcoming tracks
  private originalQueue: Track[] = [];      // Unshuffled upcoming tracks for restoring
  private history: Track[] = [];            // Previously played tracks in this session
  private isShuffle: boolean = false;
  private repeatMode: RepeatMode = 'off';

  constructor(initialTracks: Track[] = [], startIndex: number = 0) {
    if (initialTracks.length > 0) {
      const start = Math.max(0, Math.min(startIndex, initialTracks.length - 1));
      this.currentTrack = initialTracks[start] || null;
      this.queue = initialTracks.slice(start + 1);
      this.originalQueue = [...this.queue];
    }
  }

  /**
   * Returns currently active track.
   */
  public getCurrentTrack(): Track | null {
    return this.currentTrack;
  }

  /**
   * Updates the current track instance without altering queue order,
   * history, shuffle, or repeat state.
   */
  public updateCurrentTrack(track: Track): void {
    if (!this.currentTrack || !track) return;
    if (this.currentTrack.id === track.id) {
      this.currentTrack = track;
    }
  }

  /**
   * Returns list of upcoming queued tracks.
   */
  public getQueue(): Track[] {
    return [...this.queue];
  }

  /**
   * Returns history of played tracks.
   */
  public getHistory(): Track[] {
    return [...this.history];
  }

  /**
   * Sets current track and replaces the upcoming queue with context tracks (e.g. from album or playlist).
   */
  public playTrack(track: Track, contextTracks?: Track[]): void {
    if (this.currentTrack) {
      this.history.push(this.currentTrack);
    }
    this.currentTrack = track;

    if (contextTracks && contextTracks.length > 0) {
      const idx = contextTracks.findIndex(t => t.id === track.id);
      const upcoming = idx !== -1 ? contextTracks.slice(idx + 1) : contextTracks.filter(t => t.id !== track.id);
      this.originalQueue = [...upcoming];
      if (this.isShuffle) {
        this.queue = this.shuffleArray([...upcoming]);
      } else {
        this.queue = [...upcoming];
      }
    }
  }

  /**
   * Appends a track to the end of the upcoming queue.
   */
  public addToQueue(track: Track): void {
    this.queue.push(track);
    this.originalQueue.push(track);
  }

  /**
   * Inserts a track immediately next in the queue.
   */
  public playNext(track: Track): void {
    this.queue.unshift(track);
    this.originalQueue.unshift(track);
  }

  /**
   * Removes a track at a specific index from the upcoming queue.
   */
  public removeFromQueue(index: number): Track | null {
    if (index < 0 || index >= this.queue.length) return null;
    const [removed] = this.queue.splice(index, 1);
    const origIdx = this.originalQueue.findIndex(t => t.id === removed.id);
    if (origIdx !== -1) {
      this.originalQueue.splice(origIdx, 1);
    }
    return removed;
  }

  /**
   * Reorders a track within the upcoming queue.
   */
  public reorderQueue(fromIndex: number, toIndex: number): void {
    if (
      fromIndex < 0 ||
      fromIndex >= this.queue.length ||
      toIndex < 0 ||
      toIndex >= this.queue.length ||
      fromIndex === toIndex
    ) {
      return;
    }
    const [moved] = this.queue.splice(fromIndex, 1);
    this.queue.splice(toIndex, 0, moved);
  }

  /**
   * Clears all upcoming tracks from the queue.
   */
  public clearQueue(): void {
    this.queue = [];
    this.originalQueue = [];
  }

  /**
   * Advances to next track, considering queue and repeatMode.
   */
  public getNextTrack(): Track | null {
    if (this.queue.length > 0) {
      if (this.currentTrack) {
        this.history.push(this.currentTrack);
      }
      const next = this.queue.shift()!;
      // Also remove from originalQueue
      const origIdx = this.originalQueue.findIndex(t => t.id === next.id);
      if (origIdx !== -1) {
        this.originalQueue.splice(origIdx, 1);
      }
      this.currentTrack = next;
      return next;
    }

    // Queue is empty: check repeatMode
    if (this.repeatMode === 'all') {
      const allHistory = [...this.history];
      if (this.currentTrack) {
        allHistory.push(this.currentTrack);
      }
      if (allHistory.length > 0) {
        const loopStart = allHistory[0];
        const remaining = allHistory.slice(1);
        this.history = [];
        this.currentTrack = loopStart;
        this.originalQueue = [...remaining];
        this.queue = this.isShuffle ? this.shuffleArray([...remaining]) : [...remaining];
        return loopStart;
      }
    }

    return null;
  }

  /**
   * Returns previous track from history, or restarts current track.
   */
  public getPreviousTrack(): Track | null {
    if (this.history.length > 0) {
      const prev = this.history.pop()!;
      if (this.currentTrack) {
        this.queue.unshift(this.currentTrack);
        this.originalQueue.unshift(this.currentTrack);
      }
      this.currentTrack = prev;
      return prev;
    }
    return this.currentTrack;
  }

  /**
   * Called when a track ends naturally.
   * Handles 'one' (repeat current), 'all' (loop queue), and 'off' (advance or stop).
   */
  public onTrackEnded(): { nextTrack: Track | null; shouldLoopCurrent: boolean } {
    if (this.repeatMode === 'one' && this.currentTrack) {
      return { nextTrack: this.currentTrack, shouldLoopCurrent: true };
    }

    const next = this.getNextTrack();
    return { nextTrack: next, shouldLoopCurrent: false };
  }

  /**
   * Sets shuffle mode.
   */
  public setShuffle(enabled: boolean): void {
    if (this.isShuffle === enabled) return;
    this.isShuffle = enabled;

    if (enabled) {
      this.queue = this.shuffleArray([...this.queue]);
    } else {
      // Restore original relative order
      const remainingIds = new Set(this.queue.map(t => t.id));
      this.queue = this.originalQueue.filter(t => remainingIds.has(t.id));
    }
  }

  public getShuffle(): boolean {
    return this.isShuffle;
  }

  /**
   * Sets repeat mode: 'off' | 'all' | 'one'.
   */
  public setRepeatMode(mode: RepeatMode): void {
    this.repeatMode = mode;
  }

  public getRepeatMode(): RepeatMode {
    return this.repeatMode;
  }

  /**
   * Knuth-Fisher-Yates shuffle algorithm.
   */
  private shuffleArray(array: Track[]): Track[] {
    const arr = [...array];
    for (let i = arr.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1));
      [arr[i], arr[j]] = [arr[j], arr[i]];
    }
    return arr;
  }
}
