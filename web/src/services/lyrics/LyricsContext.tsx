import React, { createContext, useContext, useState, useEffect, useRef, useCallback } from 'react';
import { Track } from '../../types';
import { LyricsData } from './LyricsTypes';
import { LrcParser } from './LrcParser';
import { lyricsService } from './LyricsService';
import { usePlayback } from '../player/PlaybackContext';

export interface LyricsContextValue {
  lyricsData: LyricsData;
  activeLyricIndex: number;
  isManualScrolling: boolean;
  setManualScrolling: (isManual: boolean) => void;
  returnToCurrentLine: () => void;
  refetch: () => Promise<void>;
}

const LyricsContext = createContext<LyricsContextValue | undefined>(undefined);

export const LyricsProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const { state } = usePlayback();
  const currentTrack = state.currentTrack;
  const currentPositionMs = state.currentPositionMs;

  const [lyricsData, setLyricsData] = useState<LyricsData>({
    status: 'idle',
    trackId: '',
    provider: 'none'
  });

  const [activeLyricIndex, setActiveLyricIndex] = useState<number>(-1);
  const [isManualScrolling, setIsManualScrolling] = useState<boolean>(false);

  // Keep a ref of activeLyricIndex and current position to prevent unnecessary re-renders
  const activeLyricIndexRef = useRef<number>(-1);
  const currentTrackIdRef = useRef<string | undefined>(undefined);
  const currentPositionRef = useRef<number>(currentPositionMs);
  currentPositionRef.current = currentPositionMs;

  // Manual scroll reset callback
  const returnToCurrentLine = useCallback(() => {
    setIsManualScrolling(false);
  }, []);

  // Fetch lyrics whenever current track changes or on force refresh
  const loadLyricsForTrack = useCallback(async (track: Track | null, forceRefresh: boolean = false) => {
    if (!track) {
      setLyricsData({
        status: 'idle',
        trackId: '',
        provider: 'none'
      });
      activeLyricIndexRef.current = -1;
      setActiveLyricIndex(-1);
      setIsManualScrolling(false);
      return;
    }

    if (!forceRefresh) {
      const cached = lyricsService.getCached(track.id);
      if (cached) {
        setLyricsData(cached);
        const initialIdx = cached.syncedLines
          ? LrcParser.findActiveLyricIndex(cached.syncedLines, currentPositionRef.current)
          : -1;
        activeLyricIndexRef.current = initialIdx;
        setActiveLyricIndex(initialIdx);
        setIsManualScrolling(false);
        return;
      }
    }

    // Set loading state
    setLyricsData({
      status: 'loading',
      trackId: track.id,
      provider: 'lrclib'
    });
    activeLyricIndexRef.current = -1;
    setActiveLyricIndex(-1);
    setIsManualScrolling(false);

    try {
      const data = await lyricsService.getLyrics(track, {
        forceRefresh,
        onRetry: (attempt, maxAttempts) => {
          if (currentTrackIdRef.current === track.id) {
            setLyricsData(prev => ({
              ...prev,
              status: 'loading',
              retryAttempt: attempt,
              maxRetries: maxAttempts
            }));
          }
        }
      });
      // Ensure the track hasn't changed while awaiting
      if (currentTrackIdRef.current === track.id) {
        // Do not overwrite with idle if lookup was internally aborted for the same track
        if (data.status === 'idle') {
          return;
        }
        setLyricsData(data);
        if (data.syncedLines && data.syncedLines.length > 0) {
          const idx = LrcParser.findActiveLyricIndex(data.syncedLines, currentPositionRef.current);
          activeLyricIndexRef.current = idx;
          setActiveLyricIndex(idx);
        }
      }
    } catch (err: any) {
      if (currentTrackIdRef.current === track.id) {
        setLyricsData({
          status: 'error',
          trackId: track.id,
          provider: 'lrclib',
          errorMessage: err.message || 'Failed to load lyrics'
        });
      }
    }
  }, []);

  // Track change trigger
  useEffect(() => {
    const newTrackId = currentTrack?.id;
    if (newTrackId !== currentTrackIdRef.current) {
      currentTrackIdRef.current = newTrackId;
      loadLyricsForTrack(currentTrack);
    }
  }, [currentTrack, loadLyricsForTrack]);

  // Real-time synchronization loop: updates active line index without spamming re-renders
  useEffect(() => {
    if ((lyricsData.status !== 'synced' && lyricsData.status !== 'word_synced') || !lyricsData.syncedLines || lyricsData.syncedLines.length === 0) {
      if (activeLyricIndexRef.current !== -1) {
        activeLyricIndexRef.current = -1;
        setActiveLyricIndex(-1);
      }
      return;
    }

    const newIndex = LrcParser.findActiveLyricIndex(lyricsData.syncedLines, currentPositionMs);
    if (newIndex !== activeLyricIndexRef.current) {
      activeLyricIndexRef.current = newIndex;
      setActiveLyricIndex(newIndex);
    }
  }, [currentPositionMs, lyricsData]);

  const refetch = useCallback(async () => {
    if (currentTrack) {
      await loadLyricsForTrack(currentTrack, true);
    }
  }, [currentTrack, loadLyricsForTrack]);

  return (
    <LyricsContext.Provider
      value={{
        lyricsData,
        activeLyricIndex,
        isManualScrolling,
        setManualScrolling: setIsManualScrolling,
        returnToCurrentLine,
        refetch
      }}
    >
      {children}
    </LyricsContext.Provider>
  );
};

export function useLyrics(): LyricsContextValue {
  const context = useContext(LyricsContext);
  if (!context) {
    throw new Error('useLyrics must be used within a LyricsProvider');
  }
  return context;
}
