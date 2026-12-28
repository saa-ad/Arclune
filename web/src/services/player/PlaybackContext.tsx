import React, { createContext, useContext, useEffect, useState, useMemo } from 'react';
import { Track } from '../../types';
import { PlaybackController } from './PlaybackController';
import { PlaybackState, ProgressState } from './PlaybackTypes';
import { MediaSessionManager } from '../system/MediaSessionManager';
import { providerService } from '../api/ProviderService';

export interface PlaybackContextValue {
  controller: PlaybackController;
  state: PlaybackState;
  queue: Track[];
  history: Track[];
  playTrack: (track: Track, contextTracks?: Track[]) => Promise<void>;
  togglePlay: () => Promise<void>;
  play: () => Promise<void>;
  pause: () => void;
  skipNext: () => Promise<void>;
  skipPrevious: () => Promise<void>;
  seek: (positionMs: number) => void;
  setVolume: (volume: number) => void;
  toggleMute: () => void;
  toggleShuffle: () => void;
  cycleRepeatMode: () => void;
  addToQueue: (track: Track) => void;
  playNext: (track: Track) => void;
  removeFromQueue: (index: number) => void;
  reorderQueue: (fromIndex: number, toIndex: number) => void;
  clearQueue: () => void;
}

const PlaybackContext = createContext<PlaybackContextValue | null>(null);

// Singleton controller instance across the browser session
let globalPlaybackController: PlaybackController | null = null;

export function getPlaybackController(): PlaybackController {
  if (!globalPlaybackController) {
    globalPlaybackController = new PlaybackController(
      [],
      0,
      (track) => providerService.resolveTrackStream(track),
      (track, signal) => providerService.refreshJioSaavnTrackStream(track, signal)
    );
  }
  return globalPlaybackController;
}

export function resetGlobalPlaybackController(): void {
  globalPlaybackController = null;
}

export interface PlaybackProviderProps {
  children: React.ReactNode;
  initialTracks?: Track[];
}

export const PlaybackProvider: React.FC<PlaybackProviderProps> = ({ children, initialTracks }) => {
  const controller = useMemo(() => {
    if (initialTracks !== undefined) {
      return new PlaybackController(
        initialTracks,
        0,
        (track) => providerService.resolveTrackStream(track),
        (track, signal) => providerService.refreshJioSaavnTrackStream(track, signal)
      );
    }
    return getPlaybackController();
  }, [initialTracks]);

  const [state, setState] = useState<PlaybackState>(() => controller.getState());
  const [queue, setQueue] = useState<Track[]>(() => controller.getQueue());
  const [history, setHistory] = useState<Track[]>(() => controller.getHistory());

  useEffect(() => {
    const unsubState = controller.subscribe((newState) => {
      setState(newState);
    });

    const unsubProgress = controller.subscribeProgress((newProgress) => {
      setState(prev => {
        if (
          prev.currentPositionMs === newProgress.currentPositionMs &&
          prev.durationMs === newProgress.durationMs
        ) {
          return prev;
        }
        return {
          ...prev,
          currentPositionMs: newProgress.currentPositionMs,
          durationMs: newProgress.durationMs
        };
      });
    });

    const unsubQueue = controller.subscribeQueue((newQueue, newHistory) => {
      setQueue(newQueue);
      setHistory(newHistory);
    });

    const mediaSession = new MediaSessionManager(controller);

    return () => {
      unsubState();
      unsubProgress();
      unsubQueue();
      mediaSession.destroy();
    };
  }, [controller]);

  const value: PlaybackContextValue = useMemo(() => ({
    controller,
    state,
    queue,
    history,
    playTrack: (track, ctx) => controller.playTrack(track, ctx),
    togglePlay: () => controller.togglePlay(),
    play: () => controller.play(),
    pause: () => controller.pause(),
    skipNext: () => controller.skipNext(),
    skipPrevious: () => controller.skipPrevious(),
    seek: (pos) => controller.seek(pos),
    setVolume: (vol) => controller.setVolume(vol),
    toggleMute: () => controller.toggleMute(),
    toggleShuffle: () => controller.toggleShuffle(),
    cycleRepeatMode: () => controller.cycleRepeatMode(),
    addToQueue: (track) => controller.addToQueue(track),
    playNext: (track) => controller.playNext(track),
    removeFromQueue: (idx) => controller.removeFromQueue(idx),
    reorderQueue: (from, to) => controller.reorderQueue(from, to),
    clearQueue: () => controller.clearQueue()
  }), [controller, state, queue, history]);

  return (
    <PlaybackContext.Provider value={value}>
      {children}
    </PlaybackContext.Provider>
  );
};

/**
 * Main hook to consume playback controls and state.
 */
export const usePlayback = (): PlaybackContextValue => {
  const context = useContext(PlaybackContext);
  if (!context) {
    throw new Error('usePlayback must be used within a PlaybackProvider');
  }
  return context;
};

/**
 * Dedicated lightweight hook for progress / scrubber components.
 * Avoids re-rendering parent tree when position updates.
 */
export const usePlaybackProgress = (): ProgressState => {
  const { controller } = usePlayback();
  const [progress, setProgress] = useState<ProgressState>(() => {
    const s = controller.getState();
    const effDur = s.durationMs || s.currentTrack?.durationMs || 1000;
    return {
      currentPositionMs: s.currentPositionMs,
      durationMs: effDur,
      progressRatio: Math.min(1, s.currentPositionMs / effDur)
    };
  });

  useEffect(() => {
    const unsubscribe = controller.subscribeProgress((newProgress) => {
      setProgress(newProgress);
    });
    return unsubscribe;
  }, [controller]);

  return progress;
};
