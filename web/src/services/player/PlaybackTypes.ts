import { Track, RepeatMode, PlaybackType } from '../../types';

export type PlaybackStatus = 'idle' | 'loading' | 'playing' | 'paused' | 'buffering' | 'ended' | 'error';

export interface PlaybackState {
  currentTrack: Track | null;
  status: PlaybackStatus;
  isPlaying: boolean;
  isBuffering: boolean;
  isLoading: boolean;
  currentPositionMs: number;
  durationMs: number;
  volume: number;       // 0.0 to 1.0
  isMuted: boolean;
  shuffle: boolean;
  repeatMode: RepeatMode;
  error: string | null;
  playbackType: PlaybackType;
}

export interface ProgressState {
  currentPositionMs: number;
  durationMs: number;
  progressRatio: number;
}

export type PlaybackStateListener = (state: PlaybackState) => void;
export type ProgressListener = (progress: ProgressState) => void;
export type QueueListener = (queue: Track[], history: Track[]) => void;
