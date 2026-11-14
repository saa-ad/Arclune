import { describe, it, expect } from 'vitest';
import React from 'react';
import { BottomPlayerBar } from '../components/player/BottomPlayerBar';
import { MiniPlayer } from '../components/player/MiniPlayer';
import { PlaybackState, Track } from '../types';

describe('Web Mini-Player & BottomPlayerBar Lifecycle', () => {
  const dummyTrack: Track = {
    id: 'track:1',
    title: 'Dil Se Re',
    artist: 'A.R. Rahman',
    album: 'Dil Se',
    durationMs: 310000,
    streamUri: 'https://example.com/dilse.mp3'
  };

  const emptyPlaybackState: PlaybackState = {
    currentTrack: null,
    status: 'idle',
    isPlaying: false,
    isBuffering: false,
    isLoading: false,
    currentPositionMs: 0,
    durationMs: 0,
    volume: 0.8,
    isMuted: false,
    shuffle: false,
    repeatMode: 'off',
    error: null,
    playbackType: 'full'
  };

  const activePlaybackState: PlaybackState = {
    ...emptyPlaybackState,
    currentTrack: dummyTrack,
    status: 'playing',
    isPlaying: true,
    durationMs: 310000
  };

  it('BottomPlayerBar returns null on fresh launch when no track is selected', () => {
    const element = BottomPlayerBar({
      playbackState: emptyPlaybackState,
      onPlayPauseToggle: () => {},
      onSkipNext: () => {},
      onSkipPrevious: () => {},
      onShuffleToggle: () => {},
      onRepeatCycle: () => {},
      onSeek: () => {},
      onVolumeChange: () => {},
      onMuteToggle: () => {},
      isRightPanelOpen: false,
      rightPanelTab: 'queue',
      onToggleRightPanel: () => {}
    });

    expect(element).toBeNull();
  });

  it('BottomPlayerBar renders footer element when a track is active', () => {
    const element = BottomPlayerBar({
      playbackState: activePlaybackState,
      onPlayPauseToggle: () => {},
      onSkipNext: () => {},
      onSkipPrevious: () => {},
      onShuffleToggle: () => {},
      onRepeatCycle: () => {},
      onSeek: () => {},
      onVolumeChange: () => {},
      onMuteToggle: () => {},
      isRightPanelOpen: false,
      rightPanelTab: 'queue',
      onToggleRightPanel: () => {}
    });

    expect(element).not.toBeNull();
    const reactElement = element as React.ReactElement;
    expect(reactElement.type).toBe('footer');
  });

  it('MiniPlayer returns null on fresh launch when no track is selected', () => {
    const element = MiniPlayer({
      playbackState: emptyPlaybackState,
      onPlayPauseToggle: () => {},
      onExpand: () => {}
    });

    expect(element).toBeNull();
  });

  it('MiniPlayer renders div container when a track is active', () => {
    const element = MiniPlayer({
      playbackState: activePlaybackState,
      onPlayPauseToggle: () => {},
      onExpand: () => {}
    });

    expect(element).not.toBeNull();
    const reactElement = element as React.ReactElement;
    expect(reactElement.type).toBe('div');
  });
});
